import 'dart:async';
import 'dart:math' as math;

import 'package:flutter/gestures.dart';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:prism_ui/color.dart';
import 'package:prism_ui/icons/icons.dart';
import 'package:prism_ui/navigation_dock.dart';
import 'package:prism_ui/theme_data.dart' as prism;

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

const _previous = Glyph([
  GlyphPolyline([
    GlyphVertex(12, 5),
    GlyphVertex(12, 19),
  ], role: GlyphRole.line),
  GlyphPolyline([
    GlyphVertex(5, 12),
    GlyphVertex(12, 19, 1),
    GlyphVertex(19, 12),
  ], role: GlyphRole.line),
]);
const _next = Glyph([
  GlyphPolyline([
    GlyphVertex(12, 19),
    GlyphVertex(12, 5),
  ], role: GlyphRole.line),
  GlyphPolyline([
    GlyphVertex(5, 12),
    GlyphVertex(12, 5, 1),
    GlyphVertex(19, 12),
  ], role: GlyphRole.line),
]);
const _favorite = Glyph([
  GlyphPath('M12 20.5 4.9 13.4C.2 8.8 6.9 2.2 12 8c5.1-5.8 11.8.8 7.1 5.4Z'),
]);
const _recycle = Glyph([
  GlyphPath('M6 7.5h12l-1 12a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1Z'),
  GlyphPath('M4.5 7.5h15M9 7.5V4.8h6v2.7M10 11v6m4-6v6', role: GlyphRole.line),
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
  late int _selected = (widget.initial['selected'] as int?) ?? 3;
  late int _enabled = (widget.initial['enabled'] as int?) ?? 0;
  int? _repeatPointer;
  Offset? _repeatOrigin;
  int _activation = 0;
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
        case 'selected':
          final index = call.arguments as int;
          if (index >= 0 &&
              index < _destinations.length &&
              index != _selected) {
            setState(() => _selected = index);
          }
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
    final activation = ++_activation;
    final accepted = await _channel.invokeMethod<bool>('activate', index);
    if (mounted &&
        activation == _activation &&
        accepted == true &&
        _selected != index) {
      setState(() => _selected = index);
    }
  }

  ({
    RenderBox box,
    double left,
    double width,
    double pitch,
    double inset,
    double barBottom,
  })?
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
      width: width,
      pitch: actualPitch,
      inset: inset,
      barBottom:
          box.size.height -
          (NavigationDock.insetOf(dockContext) -
              NavigationDock.heightOf(dockContext)),
    );
  }

  // Upstream skips repeat taps on its current tab. Photo actions can repeat.
  int? _slotAt(Offset point) {
    final layout = _layout();
    if (layout == null) return null;
    final local = layout.box.globalToLocal(point);
    if (local.dx < layout.left ||
        local.dx >= layout.left + layout.width ||
        local.dy < 8 ||
        local.dy >= layout.barBottom)
      return null;
    return ((local.dx - layout.left - 4 - layout.inset) / layout.pitch)
        .floor()
        .clamp(0, 3);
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

    final origin = slot(_selected);
    final position = Offset.lerp(origin, slot(index), progress.clamp(0, 1))!;
    final binding = GestureBinding.instance;
    final viewId = View.of(context).viewId;
    if (_previewPosition == null) {
      _previewPosition = origin;
      binding.handlePointerEvent(
        PointerDownEvent(
          pointer: _previewPointer,
          viewId: viewId,
          position: origin,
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

  void _clearRepeat() {
    _repeatPointer = null;
    _repeatOrigin = null;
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
                      if (_slotAt(event.position) == _selected) {
                        _repeatPointer = event.pointer;
                        _repeatOrigin = event.position;
                      }
                    },
                    onPointerMove: (event) {
                      if (event.pointer == _repeatPointer &&
                          (event.position - _repeatOrigin!).distance >
                              kTouchSlop) {
                        _clearRepeat();
                      }
                    },
                    onPointerCancel: (event) {
                      if (event.pointer == _directPointer)
                        _directPointer = null;
                      if (event.pointer == _repeatPointer) _clearRepeat();
                    },
                    onPointerUp: (event) {
                      if (event.pointer == _directPointer)
                        _directPointer = null;
                      if (event.pointer != _repeatPointer) return;
                      _clearRepeat();
                      if (_slotAt(event.position) == _selected)
                        unawaited(_activate(_selected));
                    },
                    child: NavigationDock(
                      key: _dockKey,
                      destinations: _destinations,
                      selectedIndex: _selected,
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
