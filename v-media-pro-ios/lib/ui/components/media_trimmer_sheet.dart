import 'dart:io';
import 'package:flutter/material.dart';
import 'package:path/path.dart' as p;
import '../../app/app_scope.dart';
import '../../core/l10n/app_strings.dart';
import '../../core/utils/format_utils.dart';
import '../../engine/media_processor.dart';
import '../../engine/models/media_models.dart';
import '../../engine/storage_repository.dart';
import '../../security_billing/daily_quota_engine.dart';
import '../../security_billing/pro_models.dart';
import 'pro_gate_dialogs.dart';

Future<void> showMediaTrimmerSheet(
  BuildContext context, {
  required String filePath,
  required String title,
  required VoidCallback onOpenPlans,
  VoidCallback? onTrimCompleted,
}) async {
  final services = AppServicesScope.of(context);
  final s = AppStrings.of(context);

  if (!services.entitlements.hasAccess(ProFeature.mediaTrimmer)) {
    await showProFeatureGateDialog(
      context,
      feature: ProFeature.mediaTrimmer,
      onOpenPlans: onOpenPlans,
    );
    return;
  }

  final startCtrl = TextEditingController(text: '00:00');
  final endCtrl = TextEditingController(text: '00:30');
  var isBusy = false;
  String? errorMsg;

  await showModalBottomSheet<void>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    builder: (ctx) => StatefulBuilder(
      builder: (ctx, setState) {
        return Padding(
          padding: EdgeInsets.fromLTRB(
            20,
            20,
            20,
            MediaQuery.viewInsetsOf(ctx).bottom + 24,
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  Icon(Icons.content_cut_rounded, color: Theme.of(ctx).colorScheme.primary),
                  const SizedBox(width: 10),
                  Expanded(
                    child: Text(
                      s.t('trim_media'),
                      style: Theme.of(ctx).textTheme.titleMedium?.copyWith(fontWeight: FontWeight.bold),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 6),
              Text(
                title,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: Theme.of(ctx).textTheme.bodySmall,
              ),
              const SizedBox(height: 14),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: startCtrl,
                      decoration: InputDecoration(
                        labelText: s.t('trim_start'),
                        border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
                      ),
                    ),
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: TextField(
                      controller: endCtrl,
                      decoration: InputDecoration(
                        labelText: s.t('trim_end'),
                        border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
                      ),
                    ),
                  ),
                ],
              ),
              if (errorMsg != null) ...[
                const SizedBox(height: 8),
                Text(errorMsg!, style: TextStyle(color: Theme.of(ctx).colorScheme.error, fontSize: 12)),
              ],
              const SizedBox(height: 16),
              FilledButton.icon(
                onPressed: isBusy
                    ? null
                    : () async {
                        final st = FormatUtils.parseTimestampSeconds(startCtrl.text);
                        final en = FormatUtils.parseTimestampSeconds(endCtrl.text);
                        if (st == null || en == null || en <= st) {
                          setState(() => errorMsg = s.t('trim_invalid_range'));
                          return;
                        }
                        final decision = await services.entitlements.tryConsumeDailyQuota(
                          QuotaResource.mediaTrim,
                        );
                        if (decision is QuotaExceeded) {
                          if (ctx.mounted) {
                            Navigator.pop(ctx);
                            await showQuotaExceededDialog(
                              context,
                              exceeded: decision,
                              onOpenPlans: onOpenPlans,
                            );
                          }
                          return;
                        }
                        setState(() {
                          isBusy = true;
                          errorMsg = null;
                        });
                        try {
                          final inFile = File(filePath);
                          final dir = inFile.parent.path;
                          final ext = p.extension(filePath);
                          final base = p.basenameWithoutExtension(filePath);
                          final outFile = await MediaProcessor.trimMediaLossless(
                            inputFile: inFile,
                            startTimestamp: startCtrl.text.trim(),
                            endTimestamp: endCtrl.text.trim(),
                            outputFile: File('$dir/${base}_clip$ext'),
                          );
                          await StorageRepository.instance.insertLibraryItem(
                            MediaLibraryItem(
                              title: '$title (Clip)',
                              uploader: 'V-Media Trimmer',
                              videoUrl: '',
                              thumbnailUrl: '',
                              filePath: outFile.path,
                              extractor: 'Trimmer',
                              fileSizeBytes: await outFile.length(),
                              isAudio: const {'.mp3', '.m4a', '.aac'}.contains(ext.toLowerCase()),
                              resolutionLabel: 'Clip',
                              createdAtMs: DateTime.now().millisecondsSinceEpoch,
                            ),
                          );
                          if (ctx.mounted) {
                            Navigator.pop(ctx);
                            ScaffoldMessenger.of(context).showSnackBar(
                              SnackBar(content: Text(s.t('trim_success'))),
                            );
                            onTrimCompleted?.call();
                          }
                        } catch (e) {
                          setState(() {
                            isBusy = false;
                            errorMsg = e.toString();
                          });
                        }
                      },
                icon: isBusy
                    ? const SizedBox(
                        width: 18,
                        height: 18,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.content_cut_rounded),
                label: Text(s.t('trim_run')),
              ),
            ],
          ),
        );
      },
    ),
  );
}
