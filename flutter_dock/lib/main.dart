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
      }
    });
  }

  @override
  void dispose() {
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

  // Upstream navigation already handles switching destinations. A photo action
  // can also be repeated by tapping the already-selected destination.
  int? _slotAt(Offset point) {
    final box = _dockKey.currentContext?.findRenderObject() as RenderBox?;
    if (box == null || !box.hasSize) return null;
    final local = box.globalToLocal(point);
    final width = math.min(360.0, box.size.width - 42);
    final left = (box.size.width - width) / 2;
    if (local.dx < left ||
        local.dx >= left + width ||
        local.dy < 8 ||
        local.dy >= box.size.height - 21) {
      return null;
    }
    final span = width - 8;
    final pitch = span / _destinations.length;
    final narrow = pitch + 8 < 84;
    final actualPitch = narrow ? (span - math.min(84.0, span)) / 3 : pitch;
    final inset = narrow ? (math.min(84.0, span) - actualPitch) / 2 : 4.0;
    if (actualPitch <= 0) return null;
    return ((local.dx - left - 4 - inset) / actualPitch).floor().clamp(0, 3);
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
            final media = MediaQuery.of(context);
            return MediaQuery(
              data: media.copyWith(
                padding: EdgeInsets.zero,
                viewPadding: EdgeInsets.zero,
              ),
              child: prism.Theme(
                data: prism.ThemeData(
                  colorScheme: seededColorScheme(
                    seedColor: color,
                    brightness: dark ? Brightness.dark : Brightness.light,
                    style: ColorStyle.tinted,
                  ),
                ),
                child: Align(
                  alignment: Alignment.bottomCenter,
                  child: Listener(
                    onPointerDown: (event) {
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
                      if (event.pointer == _repeatPointer) _clearRepeat();
                    },
                    onPointerUp: (event) {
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
