import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:flutter/widgets.dart';
import 'package:photodrift_dock/main.dart';
import 'package:photodrift_dock/src/morph_icons.dart';
import 'package:photodrift_dock/src/prism/navigation_dock.dart';
import 'package:prism_ui/icons/icons.dart';
import 'package:prism_ui/surface.dart';

void main() {
  test('light dock uses neutral surfaces for colored accents', () {
    for (final seed in [
      const Color(0xff4166e8),
      const Color(0xff6ad6ba),
      const Color(0xff8054d3),
      const Color(0xfff3aec9),
    ]) {
      final scheme = dockColorScheme(seed, Brightness.light);
      expect(scheme.surface, const Color(0xffffffff));
      expect(SurfaceLevel.page.colorOf(scheme), const Color(0xffefefef));
      expect(SurfaceLevel.card.colorOf(scheme), const Color(0xffffffff));
      for (final level in [SurfaceLevel.card, SurfaceLevel.block]) {
        final color = level.colorOf(scheme);
        expect(color.r, color.g);
        expect(color.g, color.b);
      }
    }
  });
  test(
    'black and white themes keep dock labels legible at rest and lifted',
    () {
      double contrast(Color a, Color b) {
        final first = a.computeLuminance();
        final second = b.computeLuminance();
        return first > second
            ? (first + .05) / (second + .05)
            : (second + .05) / (first + .05);
      }

      for (final seed in [const Color(0xff000000), const Color(0xffffffff)]) {
        for (final brightness in Brightness.values) {
          final scheme = dockColorScheme(seed, brightness);
          final shell = SurfaceLevel.floatingOf(scheme);
          final lens = shell.next.colorOf(scheme);
          final lifted = Color.alphaBlend(
            scheme.onSurface.withValues(alpha: .08),
            lens,
          );
          expect(
            contrast(scheme.onSurfaceVariant, shell.colorOf(scheme)),
            greaterThan(7),
          );
          expect(contrast(scheme.primary, lens), greaterThan(7));
          expect(contrast(scheme.primary, lifted), greaterThan(7));
          if (brightness == Brightness.dark) {
            final tray = shell.colorOf(scheme);
            expect(tray.computeLuminance(), greaterThan(.01));
            expect(
              lens.computeLuminance(),
              greaterThan(tray.computeLuminance()),
            );
            expect(tray.r, tray.g);
            expect(tray.g, tray.b);
            expect(lifted.toARGB32(), lens.toARGB32());
          }
          if (brightness == Brightness.dark) {
            expect(scheme.surface, const Color(0xff000000));
          } else {
            expect(shell.colorOf(scheme), const Color(0xffffffff));
          }
        }
      }
    },
  );

  testWidgets(
    'photo preview moves the upstream lens without activating actions',
    (tester) async {
      tester.view.padding = FakeViewPadding(
        bottom: 36 * tester.view.devicePixelRatio,
      );
      addTearDown(tester.view.resetPadding);
      const channel = MethodChannel('photodrift/navigation_dock');
      const codec = StandardMethodCodec();
      final messenger = tester.binding.defaultBinaryMessenger;
      final actions = <int>[];
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method == 'activate') actions.add(call.arguments as int);
        return true;
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));

      await tester.pumpWidget(const PhotoDock(initial: {'enabled': 15}));
      await tester.pumpAndSettle();
      final lens = find.byWidgetPredicate(
        (widget) => widget.runtimeType.toString() == '_Lens',
      );
      double opacity() => (tester.widget(lens) as dynamic).opacity as double;
      Iterable<Glyph> visibleGlyphs() => tester
          .widgetList<GlyphIcon>(find.byType(GlyphIcon))
          .map((icon) => icon.glyph);
      expect(opacity(), 0);
      expect(visibleGlyphs(), contains(favoriteGlyphs.first));

      Future<void> preview(int slot, double progress) async {
        await messenger.handlePlatformMessage(
          channel.name,
          codec.encodeMethodCall(MethodCall('preview', [slot, progress])),
          (_) {},
        );
        await tester.pumpAndSettle();
      }

      await preview(1, .2);
      final shallow = opacity();
      expect(shallow, inExclusiveRange(.1, .45));
      await preview(1, .75);
      expect(opacity(), inExclusiveRange(shallow, .99));
      await preview(1, .2);
      expect(opacity(), closeTo(shallow, .01));
      await preview(-1, 0);
      expect(opacity(), 0);
      double? previousCenter;
      var favoriteMorphed = false;
      for (int slot = 0; slot < 4; slot++) {
        await preview(slot, 1);
        final held = tester.getRect(lens);
        expect(opacity(), greaterThan(.95));
        if (slot == 1) {
          favoriteMorphed = visibleGlyphs().any(
            favoriteGlyphs.skip(1).contains,
          );
        }
        if (previousCenter != null)
          expect(held.center.dx, greaterThan(previousCenter));
        previousCenter = held.center.dx;
      }
      await preview(-1, 0);
      expect(favoriteMorphed, isTrue);
      expect(opacity(), 0);
      expect(visibleGlyphs(), contains(favoriteGlyphs.first));
      // Each action fades out on its own slot, before the next action starts.
      for (final index in [2, 3]) {
        await preview(index, 1);
        final held = tester.getRect(lens);
        await preview(-1, 0);
        expect(opacity(), 0);
        expect(tester.getRect(lens).center.dx, closeTo(held.center.dx, 8));
      }
      await preview(0, .7);
      await preview(-1, 0);
      expect(opacity(), 0);
      expect(actions, isEmpty);
    },
  );

  testWidgets(
    'the action dock supports consecutive taps without a selected slot',
    (tester) async {
      tester.view.padding = FakeViewPadding(
        bottom: 36 * tester.view.devicePixelRatio,
      );
      addTearDown(tester.view.resetPadding);
      const channel = MethodChannel('photodrift/navigation_dock');
      final actions = <int>[];
      final messenger = tester.binding.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method != 'activate') return null;
        actions.add(call.arguments as int);
        return true;
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));

      await tester.pumpWidget(const PhotoDock(initial: {'enabled': 15}));
      await tester.pumpAndSettle();
      expect(find.byType(NavigationDock), findsOneWidget);
      expect(
        tester
            .widget<NavigationDock>(find.byType(NavigationDock))
            .selectedIndex,
        -1,
      );
      final bar = tester.getRect(find.byType(FloatingNavigationBar));
      expect(
        bar.bottom,
        tester.view.physicalSize.height / tester.view.devicePixelRatio - 36,
      );
      final next = bar.center.translate(bar.width * .36, 0);
      final previous = bar.center.translate(-bar.width * .36, 0);
      await tester.tapAt(next);
      await tester.pumpAndSettle();
      await tester.tapAt(previous);
      await tester.pumpAndSettle();
      await tester.tapAt(previous);
      await tester.pumpAndSettle();
      expect(actions, [3, 0, 0]);
    },
  );
}
