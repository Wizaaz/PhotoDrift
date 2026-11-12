import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/gestures.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:prism_ui/color.dart';
import 'package:prism_ui/icons/icons.dart';
import 'package:prism_ui/theme_data.dart' as prism;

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
  if (dark || pureBlack) {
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
          surfaceBright: dark ? _pureBlackSurfaces.surfaceBright : tray,
          surfaceContainer: dark ? _pureBlackSurfaces.surfaceContainer : lens,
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
    surfaceBright: const Color(0xfff7f7f7),
    surfaceContainer: const Color(0xffeaeaea),
  );
}

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final state = await _channel.invokeMapMethod<String, Object?>('init');
  runApp(PhotoDock(initial: state ?? const {}));
}

// Match the native drawable paths used in the header and on swipe feedback.
const _previous = Glyph([
  GlyphPath(
    'M6.9 3.3H17.9A3.6 3.6 0 0 1 21.5 6.9V16 '
    'M6.1 7.2H14A3.5 3.5 0 0 1 17.5 10.7V17.5A3.5 3.5 0 0 1 14 21H6.1A3.5 3.5 0 0 1 2.6 17.5V10.7A3.5 3.5 0 0 1 6.1 7.2Z '
    'M10 11V17.4M7 14.4L10 17.4L13 14.4',
    role: GlyphRole.line,
  ),
]);
const _next = Glyph([
  GlyphPath(
    'M6.9 3.3H17.9A3.6 3.6 0 0 1 21.5 6.9V16 '
    'M6.1 7.2H14A3.5 3.5 0 0 1 17.5 10.7V17.5A3.5 3.5 0 0 1 14 21H6.1A3.5 3.5 0 0 1 2.6 17.5V10.7A3.5 3.5 0 0 1 6.1 7.2Z '
    'M10 17.4V11M7 14L10 11L13 14',
    role: GlyphRole.line,
  ),
]);
const _favorite = Glyph([
  GlyphPath(
    'M7 3.4H17.1A3.7 3.7 0 0 1 20.8 7.1V8 '
    'M9.5 20.6H6.1A3.6 3.6 0 0 1 2.5 17V10.9A3.6 3.6 0 0 1 6.1 7.3H13.5C14.8 7.3 15.9 7.8 16.5 8.7 '
    'M16.7 21.3C15.8 20.5 11.1 17.2 11.1 14.3C11.1 11.3 14.6 10.2 16.7 12.7C18.8 10.2 22.3 11.3 22.3 14.3C22.3 17.2 17.6 20.5 16.7 21.3Z',
    role: GlyphRole.line,
  ),
]);
const _recycle = Glyph([
  GlyphPath(
    'M7 4.1L18.5 6.2M11.5 4.9L11.9 2.8L15.7 3.5L15.3 5.6 '
    'M7.4 12.9L8.65 7.9L16.6 9.45L15.85 12.9 '
    'M5 10.4H4.4A1.25 1.25 0 0 0 4.4 12.9H19.6A1.25 1.25 0 0 0 19.6 10.4H19M4.5 12.9L5.7 19.6A2.6 2.6 0 0 0 8.3 21.7H15.7A2.6 2.6 0 0 0 18.3 19.6L19.5 12.9',
    role: GlyphRole.line,
  ),
]);

class PhotoDock extends StatefulWidget {
  const PhotoDock({super.key, required this.initial});

  final Map<String, Object?> initial;

  @override
  State<PhotoDock> createState() => _PhotoDockState();
}

class _PhotoDockState extends State<PhotoDock> {
  static const _previewPointer = 0x3fff0000;
  static const _destinations = [
    NavigationDockDestination(glyph: _previous, label: '上一张'),
    NavigationDockDestination(glyph: _favorite, label: '收藏'),
    NavigationDockDestination(glyph: _recycle, label: '回收'),
    NavigationDockDestination(glyph: _next, label: '下一张'),
  ];

  final _dockKey = GlobalKey();
  late int _enabled = (widget.initial['enabled'] as int?) ?? 0;
  final _clock = Stopwatch()..start();
  Offset? _previewPosition;
  int? _directPointer;

  @override
  void initState() {
    super.initState();
    _channel.setMethodCallHandler((call) async {
      if (!mounted) return;
      switch (call.method) {
        case 'enabled':
          _enabled = call.arguments as int;
        case 'preview':
          final args = call.arguments as List<Object?>;
          _preview(args[0] as int, (args[1] as num).toDouble());
      }
    });
  }

  @override
  void dispose() {
    if (_previewPosition != null) {
      GestureBinding.instance.cancelPointer(_previewPointer);
    }
    _channel.setMethodCallHandler(null);
    super.dispose();
  }

  Future<void> _activate(int index) async {
    if ((_enabled & (1 << index)) == 0) return;
    await _channel.invokeMethod<bool>('activate', index);
  }

  ({RenderBox box, double left, double pitch, double inset, double barBottom})?
  _layout() {
    final dockContext = _dockKey.currentContext;
    if (dockContext == null) return null;
    final box = dockContext.findRenderObject() as RenderBox?;
    if (box == null || !box.hasSize) return null;
    final width = math.min(360.0, box.size.width - 42);
    final left = (box.size.width - width) / 2;
    final span = width - 8;
    final pitch = span / _destinations.length;
    final narrow = pitch + 8 < 84;
    final actualPitch = narrow ? (span - math.min(84.0, span)) / 3 : pitch;
    final inset = narrow ? (math.min(84.0, span) - actualPitch) / 2 : 4.0;
    if (actualPitch <= 0) return null;
    return (
      box: box,
      left: left,
      pitch: actualPitch,
      inset: inset,
      barBottom:
          box.size.height -
          (NavigationDock.insetOf(dockContext) -
              NavigationDock.heightOf(dockContext)),
    );
  }

  void _preview(int index, double progress) {
    if (index < 0 || index >= _destinations.length || progress <= 0) {
      _endPreview();
      return;
    }
    if (_directPointer != null) return;
    final layout = _layout();
    if (layout == null) return;
    Offset slot(int index) => layout.box.localToGlobal(
      Offset(
        layout.left + 4 + layout.inset + (index + .5) * layout.pitch,
        (8 + layout.barBottom) / 2,
      ),
    );

    final position = slot(index);
    final binding = GestureBinding.instance;
    final viewId = View.of(context).viewId;
    if (_previewPosition == null) {
      _previewPosition = position;
      binding.handlePointerEvent(
        PointerDownEvent(
          pointer: _previewPointer,
          viewId: viewId,
          position: position,
          timeStamp: _clock.elapsed,
        ),
      );
    }
    final delta = position - _previewPosition!;
    if (delta == Offset.zero) return;
    _previewPosition = position;
    binding.handlePointerEvent(
      PointerMoveEvent(
        pointer: _previewPointer,
        viewId: viewId,
        position: position,
        delta: delta,
        buttons: kPrimaryButton,
        timeStamp: _clock.elapsed,
      ),
    );
  }

  void _endPreview() {
    final position = _previewPosition;
    if (position == null) return;
    _previewPosition = null;
    // The photo view owns the commit. Never send an up event to the dock.
    GestureBinding.instance.handlePointerEvent(
      PointerCancelEvent(
        pointer: _previewPointer,
        position: position,
        timeStamp: _clock.elapsed,
      ),
    );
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
                  child: Listener(
                    onPointerDown: (event) {
                      if (event.pointer == _previewPointer) return;
                      _directPointer = event.pointer;
                    },
                    onPointerCancel: (event) {
                      if (event.pointer == _directPointer)
                        _directPointer = null;
                    },
                    onPointerUp: (event) {
                      if (event.pointer == _directPointer)
                        _directPointer = null;
                    },
                    child: NavigationDock(
                      key: _dockKey,
                      destinations: _destinations,
                      selectedIndex: -1,
                      onSelected: (index) => unawaited(_activate(index)),
                    ),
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
