import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:photodrift_dock/main.dart';
import 'package:prism_ui/navigation_dock.dart';

void main() {
  testWidgets(
    'the upstream dock opens a different action and repeats the selected action',
    (tester) async {
      const channel = MethodChannel('photodrift/navigation_dock');
      final actions = <int>[];
      final messenger = tester.binding.defaultBinaryMessenger;
      messenger.setMockMethodCallHandler(channel, (call) async {
        if (call.method != 'activate') return null;
        actions.add(call.arguments as int);
        return true;
      });
      addTearDown(() => messenger.setMockMethodCallHandler(channel, null));

      await tester.pumpWidget(
        const PhotoDock(initial: {'enabled': 15, 'selected': 3}),
      );
      await tester.pumpAndSettle();
      expect(find.byType(NavigationDock), findsOneWidget);
      final bar = tester.getRect(find.byType(FloatingNavigationBar));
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
