import 'dart:ui';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import '../l10n/app_strings.dart';

enum GlassTier { surface, card, overlay }

class CinematicGlass extends StatelessWidget {
  const CinematicGlass({
    super.key,
    required this.child,
    this.glassEnabled = true,
    this.cornerRadius = 20,
    this.tier = GlassTier.card,
    this.accentGlowAlpha = 0.14,
    this.borderWidth = 0.85,
    this.padding,
  });

  final Widget child;
  final bool glassEnabled;
  final double cornerRadius;
  final GlassTier tier;
  final double accentGlowAlpha;
  final double borderWidth;
  final EdgeInsetsGeometry? padding;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final sigma = !glassEnabled
        ? 0.0
        : switch (tier) {
            GlassTier.surface => 8.0,
            GlassTier.card => 14.0,
            GlassTier.overlay => 22.0,
          };
    final bgAlpha = !glassEnabled
        ? 0.94
        : switch (tier) {
            GlassTier.surface => isDark ? 0.42 : 0.72,
            GlassTier.card => isDark ? 0.56 : 0.80,
            GlassTier.overlay => isDark ? 0.68 : 0.86,
          };
    final baseSurface = switch (tier) {
      GlassTier.surface => scheme.surfaceContainerLow,
      GlassTier.card => scheme.surfaceContainer,
      GlassTier.overlay => scheme.surfaceContainerHigh,
    };

    final inner = Container(
      padding: padding,
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(cornerRadius),
        gradient: LinearGradient(
          begin: Alignment.topLeft,
          end: Alignment.bottomRight,
          colors: [
            baseSurface.withValues(alpha: bgAlpha),
            Color.lerp(baseSurface, scheme.primaryContainer, accentGlowAlpha)!
                .withValues(alpha: (bgAlpha - 0.06).clamp(0.25, 0.95)),
          ],
        ),
        border: Border.all(
          width: borderWidth,
          color: glassEnabled
              ? (isDark
                  ? Colors.white.withValues(alpha: 0.15)
                  : scheme.primary.withValues(alpha: 0.16))
              : scheme.outlineVariant.withValues(alpha: 0.5),
        ),
      ),
      child: child,
    );

    if (!glassEnabled || sigma <= 0) {
      return ClipRRect(
        borderRadius: BorderRadius.circular(cornerRadius),
        child: inner,
      );
    }

    return ClipRRect(
      borderRadius: BorderRadius.circular(cornerRadius),
      child: BackdropFilter(
        filter: ImageFilter.blur(sigmaX: sigma, sigmaY: sigma),
        child: inner,
      ),
    );
  }
}

class GlassBottomNavigationBar extends StatelessWidget {
  const GlassBottomNavigationBar({
    super.key,
    required this.selectedIndex,
    required this.onSelectIndex,
    required this.glassEnabled,
    this.activeDownloadCount = 0,
    this.runningTaskCount = 0,
    this.isTasksLocked = false,
  });

  final int selectedIndex;
  final ValueChanged<int> onSelectIndex;
  final bool glassEnabled;
  final int activeDownloadCount;
  final int runningTaskCount;
  final bool isTasksLocked;

  @override
  Widget build(BuildContext context) {
    final s = AppStrings.of(context);
    final scheme = Theme.of(context).colorScheme;
    final isDark = Theme.of(context).brightness == Brightness.dark;
    final bottomInset = MediaQuery.viewPaddingOf(context).bottom;

    final items = [
      (s.navQueue, Icons.download_for_offline_rounded, Icons.download_for_offline_outlined, activeDownloadCount, false),
      (s.navHub, Icons.explore_rounded, Icons.explore_outlined, 0, false),
      (s.navLibrary, Icons.video_library_rounded, Icons.video_library_outlined, 0, false),
      (s.navTasks, Icons.terminal_rounded, Icons.terminal_outlined, runningTaskCount, isTasksLocked),
      (s.navSettings, Icons.settings_rounded, Icons.settings_outlined, 0, false),
    ];

    return Container(
      decoration: BoxDecoration(
        gradient: LinearGradient(
          begin: Alignment.topCenter,
          end: Alignment.bottomCenter,
          colors: [
            Colors.transparent,
            scheme.surface.withValues(alpha: 0.42),
            scheme.surface.withValues(alpha: 0.78),
          ],
        ),
      ),
      padding: EdgeInsets.fromLTRB(14, 16, 14, bottomInset + 8),
      child: Center(
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 560),
          child: DecoratedBox(
            decoration: BoxDecoration(
              borderRadius: BorderRadius.circular(28),
              boxShadow: [
                BoxShadow(
                  color: scheme.primary.withValues(alpha: isDark ? 0.22 : 0.14),
                  blurRadius: glassEnabled ? 18 : 8,
                  offset: const Offset(0, 4),
                ),
              ],
            ),
            child: CinematicGlass(
              glassEnabled: glassEnabled,
              cornerRadius: 28,
              tier: GlassTier.overlay,
              accentGlowAlpha: 0.22,
              borderWidth: 1.0,
              padding: const EdgeInsets.symmetric(horizontal: 6),
              child: SizedBox(
                height: 66,
                child: Row(
                  children: List.generate(items.length, (idx) {
                    final (label, selIcon, unselIcon, badgeCount, isLocked) = items[idx];
                    final isSelected = idx == selectedIndex;
                    return Expanded(
                      child: InkWell(
                        borderRadius: BorderRadius.circular(22),
                        onTap: () {
                          HapticFeedback.lightImpact();
                          onSelectIndex(idx);
                        },
                        child: Column(
                          mainAxisAlignment: MainAxisAlignment.center,
                          children: [
                            AnimatedContainer(
                              duration: const Duration(milliseconds: 220),
                              width: isSelected ? 22 : 0,
                              height: 2.5,
                              decoration: BoxDecoration(
                                color: scheme.primary,
                                borderRadius: BorderRadius.circular(99),
                              ),
                            ),
                            const SizedBox(height: 3),
                            SizedBox(
                              height: 30,
                              width: 54,
                              child: Stack(
                                alignment: Alignment.center,
                                children: [
                                  AnimatedContainer(
                                    duration: const Duration(milliseconds: 220),
                                    width: isSelected ? 52 : 0,
                                    height: 30,
                                    decoration: BoxDecoration(
                                      borderRadius: BorderRadius.circular(15),
                                      gradient: isSelected
                                          ? LinearGradient(
                                              colors: [
                                                scheme.primaryContainer.withValues(alpha: 0.95),
                                                scheme.secondaryContainer.withValues(alpha: 0.78),
                                              ],
                                            )
                                          : null,
                                    ),
                                  ),
                                  Icon(
                                    isSelected ? selIcon : unselIcon,
                                    size: 20,
                                    color: isSelected
                                        ? scheme.onPrimaryContainer
                                        : scheme.onSurfaceVariant,
                                  ),
                                  if (badgeCount > 0)
                                    Positioned(
                                      top: 0,
                                      right: 4,
                                      child: Container(
                                        padding: const EdgeInsets.symmetric(horizontal: 5, vertical: 1),
                                        decoration: BoxDecoration(
                                          color: scheme.error,
                                          borderRadius: BorderRadius.circular(99),
                                        ),
                                        child: Text(
                                          badgeCount > 99 ? '99+' : '$badgeCount',
                                          style: TextStyle(
                                            color: scheme.onError,
                                            fontSize: 9,
                                            fontWeight: FontWeight.bold,
                                          ),
                                        ),
                                      ),
                                    )
                                  else if (isLocked)
                                    Positioned(
                                      top: 0,
                                      right: 2,
                                      child: Container(
                                        padding: const EdgeInsets.symmetric(horizontal: 4, vertical: 1),
                                        decoration: BoxDecoration(
                                          color: scheme.primary,
                                          borderRadius: BorderRadius.circular(99),
                                        ),
                                        child: Text(
                                          s.t('pro_badge_short'),
                                          style: TextStyle(
                                            color: scheme.onPrimary,
                                            fontSize: 7.5,
                                            fontWeight: FontWeight.w800,
                                          ),
                                        ),
                                      ),
                                    ),
                                ],
                              ),
                            ),
                            const SizedBox(height: 2),
                            Text(
                              label,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                fontSize: 10.5,
                                fontWeight: isSelected ? FontWeight.bold : FontWeight.w500,
                                color: isSelected
                                    ? scheme.primary
                                    : scheme.onSurface.withValues(alpha: 0.80),
                              ),
                            ),
                          ],
                        ),
                      ),
                    );
                  }),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
