import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';

import 'src/photo_actions.dart';

const _channel = MethodChannel('photodrift/navigation_dock');

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final state = await _channel.invokeMapMethod<String, Object?>('init');
  runApp(PhotoDock(initial: state ?? const {}));
}

class PhotoDock extends StatefulWidget {
  const PhotoDock({super.key, required this.initial});
  final Map<String, Object?> initial;

  @override
  State<PhotoDock> createState() => _PhotoDockState();
}

class _PhotoDockState extends State<PhotoDock> {
  final _preview = ValueNotifier<ActionPreview?>(null);
  late int _enabled = (widget.initial['enabled'] as int?) ?? 0;

  @override
  void initState() {
    super.initState();
    _channel.setMethodCallHandler((call) async {
      if (!mounted) return;
      switch (call.method) {
        case 'enabled':
          final mask = call.arguments as int;
          if (mask != _enabled) setState(() => _enabled = mask);
        case 'preview':
          final args = call.arguments as List<Object?>;
          final slot = args[0] as int;
          final amount = (args[1] as num).toDouble().clamp(0.0, 1.0);
          _preview.value = slot >= 0 && slot < 4 && amount > 0
              ? (index: slot, amount: amount)
              : null;
      }
    });
  }

  @override
  void dispose() {
    _channel.setMethodCallHandler(null);
    _preview.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final dark = widget.initial['dark'] == true;
    return Directionality(
      textDirection: TextDirection.ltr,
      child: MediaQuery.fromView(
        view: View.of(context),
        child: PhotoActions(
          dark: dark,
          accent: Color(
            (widget.initial['accentInk'] as int?) ??
                (dark ? 0xffafc5ff : 0xff3457d5),
          ),
          enabled: _enabled,
          preview: _preview,
          onAction: (index) {
            if ((_enabled & (1 << index)) != 0) {
              unawaited(_channel.invokeMethod<bool>('activate', index));
            }
          },
        ),
      ),
    );
  }
}
