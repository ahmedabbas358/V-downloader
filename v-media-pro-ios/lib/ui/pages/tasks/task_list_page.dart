import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../core/utils/url_normalizer.dart';
import '../../../engine/custom_command_engine.dart';
import '../../../engine/models/media_models.dart';
import '../../../engine/storage_repository.dart';
import '../../../security_billing/pro_models.dart';
import '../../components/pro_gate_dialogs.dart';
import '../settings/templates_page.dart';

class TaskListPage extends StatefulWidget {
  const TaskListPage({
    super.key,
    required this.onMenuOpen,
    required this.onOpenPlans,
  });

  final VoidCallback onMenuOpen;
  final VoidCallback onOpenPlans;

  @override
  State<TaskListPage> createState() => _TaskListPageState();
}

class _TaskListPageState extends State<TaskListPage> {
  Future<void> _openCreateTaskSheet(BuildContext context) async {
    final services = AppServicesScope.of(context);
    final s = AppStrings.of(context);

    if (!services.entitlements.hasAccess(ProFeature.customCommands)) {
      await showProFeatureGateDialog(
        context,
        feature: ProFeature.customCommands,
        onOpenPlans: widget.onOpenPlans,
      );
      return;
    }

    final templates = await StorageRepository.instance.getTemplates();
    if (!context.mounted) return;
    final urlCtrl = TextEditingController();
    var selectedTpl = templates.firstOrNull ??
        const CommandTemplate(name: 'Default', template: '-S res:720 --write-subs');

    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (ctx) => StatefulBuilder(
        builder: (ctx, setState) => Padding(
          padding: EdgeInsets.fromLTRB(20, 20, 20, MediaQuery.viewInsetsOf(ctx).bottom + 24),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Text(s.t('new_task'),
                  style: Theme.of(ctx).textTheme.titleLarge?.copyWith(fontWeight: FontWeight.bold)),
              const SizedBox(height: 12),
              TextField(
                controller: urlCtrl,
                decoration: InputDecoration(
                  hintText: s.t('paste_url_hint'),
                  border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
                  suffixIcon: IconButton(
                    icon: const Icon(Icons.content_paste_rounded),
                    onPressed: () async {
                      final clip = await Clipboard.getData(Clipboard.kTextPlain);
                      final found = SocialMediaUrlNormalizer.extractFirstUrl(clip?.text ?? '');
                      if (found != null) setState(() => urlCtrl.text = found);
                    },
                  ),
                ),
              ),
              const SizedBox(height: 14),
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text(s.t('templates_title'), style: Theme.of(ctx).textTheme.labelLarge),
                  TextButton(
                    onPressed: () {
                      Navigator.pop(ctx);
                      Navigator.of(context).push(
                        MaterialPageRoute<void>(builder: (_) => const TemplatesPage()),
                      );
                    },
                    child: Text(s.t('edit')),
                  ),
                ],
              ),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: [
                  for (final tpl in templates)
                    ChoiceChip(
                      label: Text(tpl.name),
                      selected: selectedTpl.id == tpl.id,
                      onSelected: (_) => setState(() => selectedTpl = tpl),
                    ),
                ],
              ),
              const SizedBox(height: 16),
              FilledButton.icon(
                onPressed: () async {
                  final url = SocialMediaUrlNormalizer.extractFirstUrl(urlCtrl.text);
                  if (url == null) return;
                  Navigator.pop(ctx);
                  await services.commandEngine.runTask(
                    url: url,
                    template: selectedTpl,
                    basePreferences: services.prefs.buildDownloadPreferences(),
                  );
                },
                icon: const Icon(Icons.play_arrow_rounded),
                label: Text(s.t('new_task')),
              ),
            ],
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final s = AppStrings.of(context);
    final glassEnabled = services.prefs.glassEffects;
    final bottomPad = MediaQuery.viewPaddingOf(context).bottom + 94;

    return Scaffold(
      backgroundColor: Colors.transparent,
      appBar: AppBar(
        leading: IconButton(icon: const Icon(Icons.menu_rounded), onPressed: widget.onMenuOpen),
        title: Text(s.t('running_tasks'), style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 19)),
        actions: [
          IconButton(
            icon: const Icon(Icons.code_rounded),
            tooltip: s.t('templates_title'),
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute<void>(builder: (_) => const TemplatesPage()),
            ),
          ),
        ],
      ),
      floatingActionButton: Padding(
        padding: EdgeInsets.only(bottom: bottomPad - 18),
        child: FloatingActionButton(
          onPressed: () => _openCreateTaskSheet(context),
          child: const Icon(Icons.add_rounded),
        ),
      ),
      body: AnimatedBuilder(
        animation: services.commandEngine,
        builder: (ctx, _) {
          final tasks = services.commandEngine.tasks;
          if (tasks.isEmpty) {
            return Padding(
              padding: EdgeInsets.fromLTRB(32, 32, 32, bottomPad),
              child: Column(
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  Icon(Icons.terminal_rounded,
                      size: 64, color: Theme.of(context).colorScheme.primary.withValues(alpha: 0.7)),
                  const SizedBox(height: 12),
                  Text(s.t('tasks_empty_title'),
                      style: Theme.of(context).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold)),
                  const SizedBox(height: 6),
                  Text(s.t('tasks_empty_desc'),
                      textAlign: TextAlign.center, style: Theme.of(context).textTheme.bodySmall),
                ],
              ),
            );
          }

          return ListView.separated(
            padding: EdgeInsets.fromLTRB(14, 10, 14, bottomPad),
            itemCount: tasks.length,
            separatorBuilder: (_, _) => const SizedBox(height: 10),
            itemBuilder: (_, i) {
              final rec = tasks[i];
              return InkWell(
                borderRadius: BorderRadius.circular(18),
                onTap: () => Navigator.of(context).push(
                  MaterialPageRoute<void>(builder: (_) => TaskLogPage(record: rec)),
                ),
                child: CinematicGlass(
                  glassEnabled: glassEnabled,
                  padding: const EdgeInsets.all(14),
                  child: Row(
                    children: [
                      Icon(
                        rec.state == CustomTaskRunState.completed
                            ? Icons.check_circle_rounded
                            : rec.state == CustomTaskRunState.running
                                ? Icons.hourglass_top_rounded
                                : Icons.error_outline_rounded,
                        color: rec.state == CustomTaskRunState.completed
                            ? const Color(0xFF10B981)
                            : Theme.of(context).colorScheme.primary,
                      ),
                      const SizedBox(width: 12),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(rec.templateName, style: const TextStyle(fontWeight: FontWeight.bold)),
                            Text(rec.url, maxLines: 1, overflow: TextOverflow.ellipsis,
                                style: Theme.of(context).textTheme.bodySmall),
                          ],
                        ),
                      ),
                      if (rec.state == CustomTaskRunState.running)
                        IconButton(
                          icon: const Icon(Icons.cancel_outlined),
                          onPressed: () => services.commandEngine.cancelTask(rec.id),
                        ),
                    ],
                  ),
                ),
              );
            },
          );
        },
      ),
    );
  }
}

class TaskLogPage extends StatelessWidget {
  const TaskLogPage({super.key, required this.record});
  final CustomCommandTaskRecord record;

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final engine = AppServicesScope.of(context).commandEngine;
    return Scaffold(
      appBar: AppBar(title: Text(s.t('task_log_title'))),
      body: AnimatedBuilder(
        animation: engine,
        builder: (_, _) => ListView.builder(
          padding: const EdgeInsets.all(16),
          itemCount: record.logs.length,
          itemBuilder: (_, i) => Padding(
            padding: const EdgeInsets.symmetric(vertical: 3),
            child: SelectableText(
              record.logs[i],
              style: const TextStyle(fontFamily: 'monospace', fontSize: 12.5),
            ),
          ),
        ),
      ),
    );
  }
}
