import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:photodrift_dock/main.dart';
import 'package:photodrift_dock/src/morph_icons.dart';
import 'package:prism_ui/icons/icons.dart';

const channel = MethodChannel('photodrift/navigation_dock');
const codec = StandardMethodCodec();
Finder face(int slot) => find.byKey(ValueKey('face-$slot'));

Future<void> send(WidgetTester tester, String method, Object arguments) async {
  await tester.binding.defaultBinaryMessenger.handlePlatformMessage(
    channel.name,
    codec.encodeMethodCall(MethodCall(method, arguments)),
    (_) {},
  );
  await tester.pump();
}

Future<List<int>> mount(
  WidgetTester tester, {
  int enabled = 15,
  bool dark = false,
  int? accent,
}) async {
  final calls = <int>[];
  final messenger = tester.binding.defaultBinaryMessenger;
  messenger.setMockMethodCallHandler(channel, (call) async {
    if (call.method == 'activate') calls.add(call.arguments as int);
    return true;
  });
  addTearDown(() => messenger.setMockMethodCallHandler(channel, null));
  await tester.pumpWidget(
    PhotoDock(initial: {'enabled': enabled, 'dark': dark, 'accentInk': accent}),
  );
  return calls;
}

void main() {
  testWidgets('primary commands stand out without a persistent caption', (
    tester,
  ) async {
    await mount(tester);
    expect(find.byType(Text), findsNothing);
    for (final label in ['上一张', '收藏', '待回收', '下一张']) {
      expect(find.bySemanticsLabel(label), findsOneWidget);
    }
    for (var i = 0; i < 4; i++) {
      expect(tester.getSize(face(i)), Size.square(i == 1 || i == 2 ? 62 : 48));
    }
  });

  testWidgets(
    'a press expands only its command and sends exactly one action on release',
    (tester) async {
      final calls = await mount(tester);
      final finger = await tester.startGesture(tester.getCenter(face(2)));
      await tester.pumpAndSettle();
      expect(find.text('待回收'), findsOneWidget);
      expect(find.byType(Text), findsOneWidget);
      expect(tester.getSize(face(2)).width, greaterThan(100));
      expect(calls, isEmpty);
      await finger.up();
      await tester.pumpAndSettle();
      expect(find.byType(Text), findsNothing);
      await tester.tap(face(1));
      await tester.tap(face(3));
      expect(calls, [2, 1, 3]);
    },
  );

  testWidgets(
    'dragging across commands, leaving and returning, or cancellation never activates',
    (tester) async {
      final calls = await mount(tester);
      final origin = tester.getCenter(face(1));
      final finger = await tester.startGesture(origin);
      await tester.pumpAndSettle();
      await finger.moveTo(tester.getCenter(face(2)));
      await tester.pumpAndSettle();
      expect(find.byType(Text), findsNothing);
      await finger.moveTo(origin);
      await finger.up();
      final cancel = await tester.startGesture(origin);
      await cancel.cancel();
      await tester.pumpAndSettle();
      expect(calls, isEmpty);
    },
  );

  testWidgets('disabled commands and a second pointer cannot steal a press', (
    tester,
  ) async {
    final calls = await mount(tester, enabled: 14);
    await tester.tap(face(0));
    final finger = await tester.startGesture(tester.getCenter(face(1)));
    await tester.tap(face(2));
    await tester.pumpAndSettle();
    expect(find.text('收藏'), findsOneWidget);
    await send(tester, 'enabled', 12);
    await tester.pumpAndSettle();
    await send(tester, 'enabled', 15);
    await finger.up();
    expect(find.byType(Text), findsNothing);
    expect(calls, isEmpty);
  });

  testWidgets(
    'continuous photo drag morphs glyphs, reverses and settles without triggering commands',
    (tester) async {
      final calls = await mount(tester);
      Glyph heart() => tester
          .widgetList<GlyphIcon>(find.byType(GlyphIcon))
          .elementAt(1)
          .glyph;
      expect(heart(), favoriteGlyphs.first);
      for (var i = 1; i <= 12; i++) {
        await send(tester, 'preview', [1, i / 12]);
        await tester.pump(const Duration(milliseconds: 16));
      }
      expect(favoriteGlyphs.skip(1), contains(heart()));
      final w = tester.getSize(face(1)).width;
      expect(w, greaterThan(62));
      await send(tester, 'preview', [2, 1]);
      expect(tester.getSize(face(1)).width, closeTo(w, .01));
      await tester.pumpAndSettle();
      expect(find.text('待回收'), findsOneWidget);
      expect(heart(), favoriteGlyphs.first);
      await send(tester, 'preview', [-1, 0]);
      await tester.pumpAndSettle();
      expect(find.byType(Text), findsNothing);
      expect(calls, isEmpty);
    },
  );

  testWidgets(
    'narrow screen, large text and system inset preserve minimum targets',
    (tester) async {
      tester.view.devicePixelRatio = 1;
      tester.view.physicalSize = const Size(320, 170);
      tester.view.padding = const FakeViewPadding(bottom: 36);
      tester.platformDispatcher.textScaleFactorTestValue = 2;
      addTearDown(tester.view.reset);
      addTearDown(tester.platformDispatcher.clearTextScaleFactorTestValue);
      await mount(tester, dark: true);
      expect(tester.getBottomLeft(face(1)).dy, 134);
      for (var i = 0; i < 4; i++) {
        await send(tester, 'preview', [i, 1]);
        await tester.pumpAndSettle();
        expect(find.byType(Text), findsOneWidget);
        for (final label in ['上一张', '收藏', '待回收', '下一张']) {
          final target = tester.getSize(find.bySemanticsLabel(label));
          expect(target.shortestSide, greaterThanOrEqualTo(48));
        }
      }
    },
  );

  testWidgets(
    'reduced motion reveals the command immediately without a spring or morph',
    (tester) async {
      tester.platformDispatcher.accessibilityFeaturesTestValue =
          const FakeAccessibilityFeatures(disableAnimations: true);
      addTearDown(
        tester.platformDispatcher.clearAccessibilityFeaturesTestValue,
      );
      final calls = await mount(tester);
      final finger = await tester.startGesture(tester.getCenter(face(1)));
      await tester.pump();
      expect(find.text('收藏'), findsOneWidget);
      expect(
        tester.widgetList<GlyphIcon>(find.byType(GlyphIcon)).elementAt(1).glyph,
        favoriteGlyphs.first,
      );
      expect(tester.binding.transientCallbackCount, 0);
      await finger.up();
      await tester.pump();
      expect(find.byType(Text), findsNothing);
      expect(calls, [1]);
    },
  );

  for (final dark in [false, true]) {
    testWidgets(
      'monochrome theme keeps readable icons at rest and pressed, dark=$dark',
      (tester) async {
        await mount(tester, dark: dark, accent: dark ? 0xffeeeeee : 0xff202020);
        for (final level in [0.0, 1.0]) {
          await send(tester, 'preview', [1, level]);
          await tester.pumpAndSettle();
          final box = tester.widget<DecoratedBox>(
            find
                .ancestor(of: face(1), matching: find.byType(DecoratedBox))
                .first,
          );
          final bg = (box.decoration as BoxDecoration).color!
              .computeLuminance();
          final fg = tester
              .widgetList<GlyphIcon>(find.byType(GlyphIcon))
              .elementAt(1)
              .color!
              .computeLuminance();
          final ratio = (fg + .05) / (bg + .05);
          expect(ratio > 1 ? ratio : 1 / ratio, greaterThan(4.5));
        }
      },
    );
  }
}
