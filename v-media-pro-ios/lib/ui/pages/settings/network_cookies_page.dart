import 'package:flutter/material.dart';
import 'package:webview_flutter/webview_flutter.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../engine/models/media_models.dart';
import '../../../engine/storage_repository.dart';

class NetworkCookiesPage extends StatelessWidget {
  const NetworkCookiesPage({super.key});

  @override
  Widget build(BuildContext context) {
    final services = AppServicesScope.of(context);
    final prefs = services.prefs;
    final entitlements = services.entitlements;
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(title: Text(s.t('network_cookies'))),
      body: AnimatedBuilder(
        animation: prefs,
        builder: (ctx, _) {
          final maxConc = entitlements.activeTierLimits().maxConcurrentDownloads.clamp(1, 10);
          final currentConc = prefs.concurrency.clamp(1, maxConc);
          return ListView(
            padding: const EdgeInsets.all(16),
            children: [
              SwitchListTile(
                title: Text(s.t('cellular_guard')),
                subtitle: Text(
                  prefs.cellularAllowed
                      ? (s.isArabic ? 'التحميل مسموح عبر بيانات الهاتف' : 'Allowed without prompt')
                      : (s.isArabic ? 'سيسألك التطبيق قبل التحميل عبر بيانات الهاتف' : 'Prompt before cellular download'),
                ),
                value: !prefs.cellularAllowed,
                onChanged: (guard) => prefs.setCellularAllowed(!guard),
              ),
              const Divider(height: 24),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 16),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Text(s.t('concurrency'), style: const TextStyle(fontWeight: FontWeight.w600)),
                        Text('$currentConc / $maxConc', style: TextStyle(color: scheme.primary, fontWeight: FontWeight.bold)),
                      ],
                    ),
                    Slider(
                      value: currentConc.toDouble(),
                      min: 1,
                      max: maxConc.toDouble(),
                      divisions: maxConc > 1 ? maxConc - 1 : 1,
                      label: '$currentConc',
                      onChanged: maxConc > 1 ? (v) => prefs.setConcurrency(v.round()) : null,
                    ),
                  ],
                ),
              ),
              const Divider(height: 24),
              ListTile(
                leading: const Icon(Icons.cookie_outlined),
                title: Text(s.t('cookie_profiles')),
                subtitle: Text(s.t('add_cookie_profile')),
                trailing: const Icon(Icons.chevron_right_rounded),
                onTap: () => Navigator.of(ctx).push(
                  MaterialPageRoute<void>(builder: (_) => const CookieProfilesPage()),
                ),
              ),
            ],
          );
        },
      ),
    );
  }
}

class CookieProfilesPage extends StatefulWidget {
  const CookieProfilesPage({super.key});

  @override
  State<CookieProfilesPage> createState() => _CookieProfilesPageState();
}

class _CookieProfilesPageState extends State<CookieProfilesPage> {
  List<CookieProfile> _profiles = const [];
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final rows = await StorageRepository.instance.getCookieProfiles();
    if (!mounted) return;
    setState(() {
      _profiles = rows;
      _loading = false;
    });
  }

  Future<void> _addManualDialog() async {
    final s = AppStrings.of(context);
    final urlCtrl = TextEditingController(text: 'https://www.youtube.com');
    final bodyCtrl = TextEditingController();
    await showDialog<void>(
      context: context,
      builder: (ctx) => AlertDialog(
        title: Text(s.t('cookie_profiles')),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(controller: urlCtrl, decoration: const InputDecoration(labelText: 'Domain URL')),
            const SizedBox(height: 10),
            TextField(
              controller: bodyCtrl,
              maxLines: 4,
              decoration: const InputDecoration(labelText: 'Cookies (Netscape or key=val; ...)'),
            ),
          ],
        ),
        actions: [
          TextButton(onPressed: () => Navigator.pop(ctx), child: Text(s.t('cancel'))),
          FilledButton(
            onPressed: () async {
              if (urlCtrl.text.trim().isEmpty || bodyCtrl.text.trim().isEmpty) return;
              await StorageRepository.instance.saveCookieProfile(
                CookieProfile(
                  url: urlCtrl.text.trim(),
                  content: bodyCtrl.text.trim(),
                  updatedAtMs: DateTime.now().millisecondsSinceEpoch,
                ),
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
    final glassEnabled = AppServicesScope.of(context).prefs.glassEffects;
    final scheme = Theme.of(context).colorScheme;

    return Scaffold(
      appBar: AppBar(
        title: Text(s.t('cookie_profiles')),
        actions: [
          IconButton(
            icon: const Icon(Icons.edit_note_rounded),
            onPressed: _addManualDialog,
            tooltip: 'Paste Cookies',
          ),
        ],
      ),
      floatingActionButton: FloatingActionButton.extended(
        onPressed: () async {
          await Navigator.of(context).push(
            MaterialPageRoute<void>(
              builder: (_) => const CookieWebViewPage(initialUrl: 'https://www.youtube.com'),
            ),
          );
          await _load();
        },
        icon: const Icon(Icons.language_rounded),
        label: Text(s.t('open_browser_cookies')),
      ),
      body: _loading
          ? const Center(child: CircularProgressIndicator())
          : _profiles.isEmpty
              ? Center(child: Text(s.t('add_cookie_profile')))
              : ListView.builder(
                  padding: const EdgeInsets.fromLTRB(16, 12, 16, 96),
                  itemCount: _profiles.length,
                  itemBuilder: (ctx, i) {
                    final item = _profiles[i];
                    return Padding(
                      padding: const EdgeInsets.only(bottom: 10),
                      child: CinematicGlass(
                        glassEnabled: glassEnabled,
                        child: ListTile(
                          leading: Icon(Icons.cookie_rounded, color: scheme.primary),
                          title: Text(item.url, maxLines: 1, overflow: TextOverflow.ellipsis),
                          subtitle: Text('${item.content.length} bytes'),
                          trailing: IconButton(
                            icon: Icon(Icons.delete_outline_rounded, color: scheme.error),
                            onPressed: () async {
                              if (item.id != null) {
                                await StorageRepository.instance.deleteCookieProfile(item.id!);
                                await _load();
                              }
                            },
                          ),
                        ),
                      ),
                    );
                  },
                ),
    );
  }
}

/// Interactive WKWebView browser to sign in to platforms, capture session cookies locally,
/// and forward the active URL straight into the Download Queue.
class CookieWebViewPage extends StatefulWidget {
  const CookieWebViewPage({
    super.key,
    required this.initialUrl,
    this.onUrlCapturedForDownload,
  });

  final String initialUrl;
  final void Function(String capturedUrl)? onUrlCapturedForDownload;

  @override
  State<CookieWebViewPage> createState() => _CookieWebViewPageState();
}

class _CookieWebViewPageState extends State<CookieWebViewPage> {
  WebViewController? _controller;
  String _currentUrl = '';
  bool _loading = true;
  bool _platformUnsupported = false;

  @override
  void initState() {
    super.initState();
    _currentUrl = widget.initialUrl;
    try {
      final ctrl = WebViewController()
        ..setJavaScriptMode(JavaScriptMode.unrestricted)
        ..setNavigationDelegate(
          NavigationDelegate(
            onPageStarted: (url) => setState(() {
              _currentUrl = url;
              _loading = true;
            }),
            onPageFinished: (url) => setState(() {
              _currentUrl = url;
              _loading = false;
            }),
          ),
        )
        ..loadRequest(Uri.parse(widget.initialUrl));
      _controller = ctrl;
    } catch (_) {
      _platformUnsupported = true;
      _loading = false;
    }
  }

  Future<void> _saveCurrentCookies() async {
    final s = AppStrings.of(context);
    if (_controller == null) return;
    try {
      final raw = await _controller!.runJavaScriptReturningResult('document.cookie');
      var cookieStr = raw.toString();
      if (cookieStr.startsWith('"') && cookieStr.endsWith('"') && cookieStr.length >= 2) {
        cookieStr = cookieStr.substring(1, cookieStr.length - 1);
      }
      await StorageRepository.instance.saveCookieProfile(
        CookieProfile(
          url: _currentUrl,
          content: cookieStr,
          updatedAtMs: DateTime.now().millisecondsSinceEpoch,
        ),
      );
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(s.t('save'))),
      );
    } catch (_) {}
  }

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    return Scaffold(
      appBar: AppBar(
        title: Text(_currentUrl, maxLines: 1, overflow: TextOverflow.ellipsis, style: const TextStyle(fontSize: 13)),
        actions: [
          IconButton(
            icon: const Icon(Icons.cookie_outlined),
            tooltip: s.t('save'),
            onPressed: _saveCurrentCookies,
          ),
          if (widget.onUrlCapturedForDownload != null)
            FilledButton.tonalIcon(
              onPressed: () {
                widget.onUrlCapturedForDownload!(_currentUrl);
                Navigator.pop(context);
              },
              icon: const Icon(Icons.download_rounded, size: 18),
              label: Text(s.t('download')),
            ),
          const SizedBox(width: 6),
        ],
      ),
      body: Column(
        children: [
          if (_loading) const LinearProgressIndicator(minHeight: 2),
          Expanded(
            child: _platformUnsupported || _controller == null
                ? Center(child: Text(widget.initialUrl))
                : WebViewWidget(controller: _controller!),
          ),
        ],
      ),
    );
  }
}
