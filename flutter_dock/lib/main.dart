import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:prism_ui/color.dart';
import 'package:prism_ui/theme_data.dart' as prism;

import 'src/morph_icons.dart';
import 'src/prism/navigation_dock.dart';

const _channel = MethodChannel('photodrift/navigation_dock');

final _pureBlackSurfaces = seededColorScheme(
  seedColor: const Color(0xff000000),
  brightness: Brightness.dark,
  style: ColorStyle.monochrome,
).toPureBlack(true);

Color _neutral(Color color) {
  final gray = (color.g * 255).round();
  return Color.fromARGB(255, gray, gray, gray);
}

prism.ColorScheme dockColorScheme(Color seed, Brightness brightness) {
  final argb = seed.toARGB32();
  final pureBlack = argb == 0xff000000;
  final monochrome = pureBlack || argb == 0xffffffff;
  final scheme = seededColorScheme(
    seedColor: seed,
    brightness: brightness,
    style: monochrome ? ColorStyle.monochrome : ColorStyle.tinted,
  );
  final dark = brightness == Brightness.dark;
  if (dark) {
    // Prism places the floating bar at block depth and its lens at inset depth.
    final tray = _neutral(_pureBlackSurfaces.surfaceContainerHigh);
    final lens = _neutral(_pureBlackSurfaces.surfaceContainerHighest);
    const white = Color(0xffffffff);
    return scheme
        .toPureBlack(dark)
        .copyWith(
          primary: monochrome ? white : scheme.primary,
          onSurfaceVariant: white,
          // NavigationDock blends onSurface over its lifted lens.
          onSurface: lens,
          surfaceBright: _pureBlackSurfaces.surfaceBright,
          surfaceContainer: _pureBlackSurfaces.surfaceContainer,
          surfaceContainerHigh: tray,
          surfaceContainerHighest: lens,
        );
  }
  const ink = Color(0xff161616);
  return scheme.copyWith(
    primary: monochrome ? ink : scheme.primary,
    surface: const Color(0xffffffff),
    onSurface: ink,
    onSurfaceVariant: ink,
    surfaceBright: const Color(0xffffffff),
    surfaceContainer: const Color(0xffefefef),
  );
}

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
  static const _destinations = [
    NavigationDockDestination(glyphs: previousGlyphs, label: '上一张'),
    NavigationDockDestination(glyphs: favoriteGlyphs, label: '收藏'),
    NavigationDockDestination(glyphs: recycleGlyphs, label: '回收'),
    NavigationDockDestination(glyphs: nextGlyphs, label: '下一张'),
  ];

  final _preview = ValueNotifier<DockPreview?>(null);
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
          _preview.value =
              slot >= 0 && slot < _destinations.length && amount > 0
              ? (index: slot, amount: amount)
              : null;
      }
    });
  }

  @override
  void dispose() {
    _preview.dispose();
    _channel.setMethodCallHandler(null);
    super.dispose();
  }

  Future<void> _activate(int index) async {
    if ((_enabled & (1 << index)) == 0) return;
    await _channel.invokeMethod<bool>('activate', index);
  }

  @override
  Widget build(BuildContext context) {
    final dark = widget.initial['dark'] == true;
    final color = Color((widget.initial['accent'] as int?) ?? 0xff4166e8);
    return Directionality(
      textDirection: TextDirection.ltr,
      child: MediaQuery.fromView(
        view: View.of(context),
        child: Builder(
          builder: (context) {
            return MediaQuery.removePadding(
              context: context,
              removeTop: true,
              removeLeft: true,
              removeRight: true,
              child: prism.Theme(
                data: prism.ThemeData(
                  colorScheme: dockColorScheme(
                    color,
                    dark ? Brightness.dark : Brightness.light,
                  ),
                ),
                child: Align(
                  alignment: Alignment.bottomCenter,
                  child: NavigationDock(
                    preview: _preview,
                    enabled: _enabled,
                    destinations: _destinations,
                    selectedIndex: -1,
                    onSelected: (index) => unawaited(_activate(index)),
                  ),
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}
