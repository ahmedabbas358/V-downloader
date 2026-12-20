import 'package:flutter/material.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../engine/custom_command_engine.dart';
import '../../../engine/models/media_models.dart';
import '../../../engine/storage_repository.dart';

class TemplatesPage extends StatefulWidget {
  const TemplatesPage({super.key});

  @override
  State<TemplatesPage> createState() => _TemplatesPageState();
}

class _TemplatesPageState extends State<TemplatesPage> {
  List<CommandTemplate> _templates = const [];
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final list = await StorageRepository.instance.getTemplates();
    if (!mounted) return;
    setState(() {
      _templates = list;
      _loading = false;
    });
  }

  Future<void> _openEditor([CommandTemplate? existing]) async {
    final s = AppStrings.of(context);
    final nameCtrl = TextEditingController(text: existing?.name ?? '');
    final cmdCtrl = TextEditingController(text: existing?.template ?? '-S res:720 --write-subs --convert-subs srt');

    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(existing == null ? s.t('new_template') : s.t('edit')),
        content: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              TextField(
                controller: nameCtrl,
                decoration: InputDecoration(labelText: s.t('template_name')),
              ),
              const SizedBox(height: 12),
              TextField(
                controller: cmdCtrl,
                maxLines: 3,
                decoration: InputDecoration(
                  labelText: s.t('template_cmd'),
                  hintText: '-x --audio-format mp3 --write-subs',
                ),
              ),
              const SizedBox(height: 10),
              Align(
                alignment: AlignmentDirectional.centerStart,
                child: Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  children: [
                    for (final flag in [
                      '-x --audio-format mp3',
                      '-S res:1080',
                      '--write-subs --sub-langs ar,en',
                      '--embed-subs',
                      '--download-sections *00:00-00:30',
                    ])
                      ActionChip(
                        label: Text(flag, style: const TextStyle(fontSize: 11)),
                        onPressed: () {
                          final cur = cmdCtrl.text.trim();
                          cmdCtrl.text = cur.isEmpty ? flag : '$cur $flag';
                        },
                      ),
                  ],
                ),
              ),
            ],
          ),
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx), child: Text(s.t('cancel'))),
          FilledButton(
            onPressed: () async {
              final n = nameCtrl.text.trim();
              final t = cmdCtrl.text.trim();
              if (n.isEmpty || t.isEmpty) return;
              await StorageRepository.instance.saveTemplate(
                CommandTemplate(id: existing?.id, name: n, template: t),
              );
              if (ctx.mounted) Navigator.pop(ctx);
              await _load();
            },
            child: Text(s.t('save')),
          ),
        ],
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final services = AppServicesScope.of(context);
    final glassEnabled = services.prefs.glassEffects;
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(title: Text(s.t('templates_title'))),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () => _openEditor(),
        icon: const Icon(Icons.add_rounded),
        label: Text(s.t('new_template')),
      ),
      body: _loading
          ? const Center(child: CircularProgressIndicator())
          : _templates.isEmpty
              ? Center(child: Text(s.t('tasks_empty_title')))
              : ListView.builder(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 100),
                  itemCount: _templates.length,
                  itemBuilder: (ctx, i) {
                    final tpl = _templates[i];
                    final parsed = CustomCommandEngine.parseArgsToPreferences(
                      tpl.template,
                      services.prefs.buildDownloadPreferences(),
                    );
                    return Padding(
                      padding: const EdgeInsets.only(bottom: 10),
                      child: CinematicGlass(
                        glassEnabled: glassEnabled,
                        padding: const EdgeInsets.all(14),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Row(
                              children: [
                                Icon(Icons.terminal_rounded, color: scheme.primary, size: 20),
                                const SizedBox(width: 8),
                                Expanded(
                                  child: Text(
                                    tpl.name,
                                    style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 15),
                                  ),
                                ),
                                IconButton(
                                  icon: const Icon(Icons.edit_outlined, size: 20),
                                  onPressed: () => _openEditor(tpl),
                                ),
                                IconButton(
                                  icon: Icon(Icons.delete_outline_rounded, size: 20, color: scheme.error),
                                  onPressed: () async {
                                    if (tpl.id != null) {
                                      await StorageRepository.instance.deleteTemplate(tpl.id!);
                                      await _load();
                                    }
                                  },
                                ),
                              ],
                            ),
                            const SizedBox(height: 6),
                            Container(
                              width: double.infinity,
                              padding: const EdgeInsets.all(10),
                              decoration: BoxDecoration(
                                color: Colors.black.withValues(alpha: 0.35),
                                borderRadius: BorderRadius.circular(10),
                              ),
                              child: Text(
                                tpl.template,
                                style: const TextStyle(fontFamily: 'monospace', fontSize: 12),
                              ),
                            ),
                            const SizedBox(height: 8),
                            Wrap(
                              spacing: 6,
                              runSpacing: 4,
                              children: [
                                Chip(
                                  label: Text(
                                    parsed.extractAudio
                                        ? 'Audio · ${parsed.audioFormat.ext.toUpperCase()}'
                                        : 'Res #${parsed.videoResolution}',
                                    style: const TextStyle(fontSize: 11),
                                  ),
                                ),
                                if (parsed.downloadSubtitle)
                                  Chip(
                                    label: Text(
                                      'Subs: ${parsed.subtitleTargetFormat.ext.toUpperCase()}',
                                      style: const TextStyle(fontSize: 11),
                                    ),
                                  ),
                                if (parsed.videoClip)
                                  Chip(
                                    label: Text(
                                      'Clip ${parsed.clipStart}-${parsed.clipEnd}',
                                      style: const TextStyle(fontSize: 11),
                                    ),
                                  ),
                              ],
                            ),
                          ],
                        ),
                      ),
                    );
                  },
                ),
    );
  }
}
