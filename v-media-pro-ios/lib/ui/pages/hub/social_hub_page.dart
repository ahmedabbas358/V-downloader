import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../../../app/app_scope.dart';
import '../../../core/l10n/app_strings.dart';
import '../../../core/theme/glass_widgets.dart';
import '../../../core/utils/url_normalizer.dart';
import '../queue/download_config_sheet.dart';
import '../settings/network_cookies_page.dart';

class HubPlatformItem {
  const HubPlatformItem(this.name, this.category, this.baseUrl, this.icon);
  final String name;
  final String category;
  final String baseUrl;
  final IconData icon;
}

class SocialHubPage extends StatefulWidget {
  const SocialHubPage({
    super.key,
    required this.onMenuOpen,
    required this.onOpenPlans,
  });

  final VoidCallback onMenuOpen;
  final VoidCallback onOpenPlans;

  @override
  State<SocialHubPage> createState() => _SocialHubPageState();
}

class _SocialHubPageState extends State<SocialHubPage> {
  final _urlCtrl = TextEditingController();
  String _selectedCat = 'All';

  static const _platforms = <HubPlatformItem>[
    HubPlatformItem('YouTube', 'Video', 'https://www.youtube.com', Icons.play_circle_fill_rounded),
    HubPlatformItem('TikTok', 'Social', 'https://www.tiktok.com', Icons.music_video_rounded),
    HubPlatformItem('Instagram', 'Social', 'https://www.instagram.com', Icons.camera_alt_rounded),
    HubPlatformItem('X (Twitter)', 'Social', 'https://x.com', Icons.alternate_email_rounded),
    HubPlatformItem('Facebook', 'Social', 'https://www.facebook.com', Icons.public_rounded),
    HubPlatformItem('Reddit', 'Social', 'https://www.reddit.com', Icons.forum_rounded),
    HubPlatformItem('Pinterest', 'Media', 'https://www.pinterest.com', Icons.push_pin_rounded),
    HubPlatformItem('Vimeo', 'Video', 'https://vimeo.com', Icons.videocam_rounded),
    HubPlatformItem('Dailymotion', 'Video', 'https://www.dailymotion.com', Icons.ondemand_video_rounded),
    HubPlatformItem('Twitch', 'Video', 'https://www.twitch.tv', Icons.live_tv_rounded),
    HubPlatformItem('Bilibili', 'Video', 'https://www.bilibili.com', Icons.smart_display_rounded),
    HubPlatformItem('Rumble', 'Video', 'https://rumble.com', Icons.play_arrow_rounded),
    HubPlatformItem('SoundCloud', 'Music', 'https://soundcloud.com', Icons.graphic_eq_rounded),
    HubPlatformItem('Bandcamp', 'Music', 'https://bandcamp.com', Icons.album_rounded),
    HubPlatformItem('Mixcloud', 'Music', 'https://www.mixcloud.com', Icons.headphones_rounded),
    HubPlatformItem('YouTube Music', 'Music', 'https://music.youtube.com', Icons.library_music_rounded),
    HubPlatformItem('TED', 'Education', 'https://www.ted.com', Icons.school_rounded),
    HubPlatformItem('Coursera', 'Education', 'https://www.coursera.org', Icons.menu_book_rounded),
    HubPlatformItem('Khan Academy', 'Education', 'https://www.khanacademy.org', Icons.cast_for_education_rounded),
    HubPlatformItem('GitHub', 'Education', 'https://github.com', Icons.code_rounded),
    HubPlatformItem('BBC', 'News', 'https://www.bbc.com', Icons.newspaper_rounded),
    HubPlatformItem('Al Jazeera', 'News', 'https://www.aljazeera.com', Icons.language_rounded),
    HubPlatformItem('CNN', 'News', 'https://www.cnn.com', Icons.article_rounded),
    HubPlatformItem('Imgur', 'Media', 'https://imgur.com', Icons.photo_library_rounded),
  ];

  @override
  void dispose() {
    _urlCtrl.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final glassEnabled = AppServicesScope.of(context).prefs.glassEffects;
    final bottomPad = MediaQuery.viewPaddingOf(context).bottom + 94;

    final cats = [
      ('All', s.t('cat_all')),
      ('Social', s.t('cat_social')),
      ('Video', s.t('cat_video')),
      ('Music', s.t('cat_music')),
      ('Education', s.t('cat_education')),
      ('News', s.t('cat_news')),
      ('Media', s.t('cat_media')),
    ];
    final items = _selectedCat == 'All'
        ? _platforms
        : _platforms.where((p) => p.category == _selectedCat).toList();

    return Scaffold(
      backgroundColor: Colors.transparent,
      appBar: AppBar(
        leading: IconButton(icon: const Icon(Icons.menu_rounded), onPressed: widget.onMenuOpen),
        title: Text(s.t('social_hub_title'), style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 19)),
      ),
      body: CustomScrollView(
        slivers: [
          SliverToBoxAdapter(
            child: Padding(
              padding: const EdgeInsets.fromLTRB(16, 4, 16, 12),
              child: CinematicGlass(
                glassEnabled: glassEnabled,
                padding: const EdgeInsets.all(14),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.stretch,
                  children: [
                    Text(s.t('hub_paste_desc'), style: Theme.of(context).textTheme.bodySmall),
                    const SizedBox(height: 10),
                    Row(
                      children: [
                        Expanded(
                          child: TextField(
                            controller: _urlCtrl,
                            decoration: InputDecoration(
                              hintText: s.t('paste_url_hint'),
                              isDense: true,
                              border: OutlineInputBorder(borderRadius: BorderRadius.circular(14)),
                              suffixIcon: IconButton(
                                icon: const Icon(Icons.content_paste_rounded, size: 19),
                                onPressed: () async {
                                  final c = await Clipboard.getData(Clipboard.kTextPlain);
                                  final found = SocialMediaUrlNormalizer.extractFirstUrl(c?.text ?? '');
                                  if (found != null) setState(() => _urlCtrl.text = found);
                                },
                              ),
                            ),
                          ),
                        ),
                        const SizedBox(width: 8),
                        FilledButton(
                          onPressed: () {
                            final url = SocialMediaUrlNormalizer.extractFirstUrl(_urlCtrl.text);
                            if (url == null) return;
                            showDownloadConfigureSheet(
                              context,
                              initialUrl: url,
                              onOpenPlans: widget.onOpenPlans,
                            );
                          },
                          child: Text(s.t('download')),
                        ),
                      ],
                    ),
                  ],
                ),
              ),
            ),
          ),
          SliverToBoxAdapter(
            child: SizedBox(
              height: 44,
              child: ListView(
                scrollDirection: Axis.horizontal,
                padding: const EdgeInsets.symmetric(horizontal: 16),
                children: [
                  for (final (key, label) in cats)
                    Padding(
                      padding: const EdgeInsets.only(right: 8),
                      child: ChoiceChip(
                        label: Text(label),
                        selected: _selectedCat == key,
                        onSelected: (_) => setState(() => _selectedCat = key),
                      ),
                    ),
                ],
              ),
            ),
          ),
          SliverPadding(
            padding: EdgeInsets.fromLTRB(16, 12, 16, bottomPad),
            sliver: SliverGrid(
              delegate: SliverChildBuilderDelegate(
                (ctx, idx) {
                  final p = items[idx];
                  return InkWell(
                    borderRadius: BorderRadius.circular(18),
                    onTap: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => CookieWebViewPage(
                          initialUrl: p.baseUrl,
                          onUrlCapturedForDownload: (capturedUrl) {
                            showDownloadConfigureSheet(
                              context,
                              initialUrl: capturedUrl,
                              onOpenPlans: widget.onOpenPlans,
                            );
                          },
                        ),
                      ),
                    ),
                    child: CinematicGlass(
                      glassEnabled: glassEnabled,
                      cornerRadius: 18,
                      padding: const EdgeInsets.all(10),
                      child: Column(
                        mainAxisAlignment: MainAxisAlignment.center,
                        children: [
                          Icon(p.icon, size: 28, color: Theme.of(context).colorScheme.primary),
                          const SizedBox(height: 6),
                          Text(
                            p.name,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            textAlign: TextAlign.center,
                            style: const TextStyle(fontWeight: FontWeight.bold, fontSize: 12),
                          ),
                        ],
                      ),
                    ),
                  );
                },
                childCount: items.length,
              ),
              gridDelegate: const SliverGridDelegateWithFixedCrossAxisCount(
                crossAxisCount: 3,
                mainAxisSpacing: 10,
                crossAxisSpacing: 10,
                childAspectRatio: 1.05,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
