import 'dart:math' as math;

import 'package:flutter/foundation.dart';
import 'package:flutter/widgets.dart';
import 'package:prism_ui/icons/icons.dart';

import 'morph_icons.dart';
import 'prism/dock_spring.dart';

typedef ActionPreview = ({int index, double amount});

const _actions = [
  (name: '上一张', glyphs: previousGlyphs),
  (name: '收藏', glyphs: favoriteGlyphs),
  (name: '待回收', glyphs: recycleGlyphs),
  (name: '下一张', glyphs: nextGlyphs),
];

final _follow = SpringDescription.withDampingRatio(
  mass: 1,
  stiffness: 1024,
  ratio: .9,
);
final _release = SpringDescription.withDampingRatio(
  mass: 1,
  stiffness: 430,
  ratio: .76,
);

/// A press belongs to one command until release. Swiping the photo drives
/// the same springs, but never calls onAction.
class PhotoActions extends StatefulWidget {
  const PhotoActions({
    super.key,
    required this.dark,
    required this.accent,
    required this.enabled,
    required this.preview,
    required this.onAction,
  });

  final bool dark;
  final Color accent;
  final int enabled;
  final ValueListenable<ActionPreview?> preview;
  final ValueChanged<int> onAction;

  @override
  State<PhotoActions> createState() => _PhotoActionsState();
}

class _PhotoActionsState extends State<PhotoActions>
    with TickerProviderStateMixin {
  late final _springs = List.generate(4, (_) => DockSpring(this, 0));
  late final _motion = Listenable.merge(_springs);
  bool _reduce = false;
  int? _held;
  int? _pointer;
  Rect _pressBounds = Rect.zero;

  bool _enabled(int i) => (widget.enabled & (1 << i)) != 0;

  @override
  void initState() {
    super.initState();
    widget.preview.addListener(_sync);
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    _reduce = MediaQuery.disableAnimationsOf(context);
    _sync();
  }

  @override
  void didUpdateWidget(PhotoActions oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.preview != widget.preview) {
      oldWidget.preview.removeListener(_sync);
      widget.preview.addListener(_sync);
    }
    if (_held != null && !_enabled(_held!)) {
      _held = _pointer = null;
    }
    _sync();
  }

  void _sync() {
    final preview = widget.preview.value;
    final active = _held ?? preview?.index;
    final progress = _held != null ? 1.0 : preview?.amount ?? 0.0;
    for (var i = 0; i < 4; i++) {
      final spring = _springs[i];
      final amount = active == i && _enabled(i) ? progress : 0.0;
      if (_reduce) {
        spring.jumpTo(amount);
      } else if (spring.target != amount) {
        spring.springTo(amount, amount > 0 ? _follow : _release);
      }
    }
  }

  @override
  void dispose() {
    widget.preview.removeListener(_sync);
    for (final spring in _springs) {
      spring.dispose();
    }
    super.dispose();
  }

  void _press(int index, PointerDownEvent event, double width) {
    if (_held != null || !_enabled(index)) return;
    _pointer = event.pointer;
    // The button grows under the finger. Keep its original cancellation edge.
    _pressBounds = (event.position - event.localPosition) & Size(width, 62);
    _held = index;
    _sync();
  }

  void _end(PointerEvent event) {
    final index = _held;
    if (index == null || event.pointer != _pointer) return;
    final inside = _pressBounds.contains(event.position);
    if (inside && event is PointerMoveEvent) return;
    _held = _pointer = null;
    _sync();
    if (inside && event is PointerUpEvent && _enabled(index)) {
      widget.onAction(index);
    }
  }

  @override
  Widget build(BuildContext context) {
    // Match FlutterDockHost, leaving the transparent shadow and gesture area
    // outside the hit targets.
    final bottom = math.max(21.0, MediaQuery.paddingOf(context).bottom);
    return Align(
      alignment: Alignment.bottomCenter,
      child: Padding(
        padding: EdgeInsets.only(bottom: bottom),
        child: LayoutBuilder(
          builder: (context, bounds) {
            final width = (bounds.maxWidth - 42).clamp(0.0, 320.0);
            return SizedBox(
              width: width,
              height: 62,
              child: AnimatedBuilder(
                animation: _motion,
                builder: (context, _) {
                  final amounts = _springs
                      .map((s) => s.value.clamp(0.0, 1.0))
                      .toList();
                  final total = amounts.reduce((a, b) => a + b);
                  // Borrow space from the other commands, preserving at least
                  // 48dp per target even while two springs overlap on reversal.
                  final growth =
                      math.min(56.0, math.max(0.0, width - 4 * 48)) /
                      math.max(1.0, total);
                  final base = (width - total * growth) / 4;
                  return Row(
                    children: [
                      for (var i = 0; i < 4; i++)
                        _button(i, base + amounts[i] * growth, amounts[i]),
                    ],
                  );
                },
              ),
            );
          },
        ),
      ),
    );
  }

  Widget _button(int index, double width, double amount) {
    final action = _actions[index];
    final enabled = _enabled(index);
    final primary = index == 1 || index == 2;
    final dark = widget.dark;
    final surface = Color(dark ? 0xff262626 : 0xffffffff);
    final ink = switch (index) {
      1 => widget.accent,
      2 => Color(dark ? 0xfff1afb7 : 0xff9b3a4a),
      _ => Color(dark ? 0xffeeeeee : 0xff38383c),
    };
    final idle = Color.lerp(surface, ink, primary ? .085 : 0)!;
    final fill = Color.lerp(idle, ink, Curves.easeInOut.transform(amount))!;
    final contrast = fill.computeLuminance() > .179
        ? const Color(0xff000000)
        : const Color(0xffffffff);
    final foreground = Color.lerp(ink, contrast, (amount * 2).clamp(0.0, 1.0))!;
    final height = math
        .min(width - 6, primary ? 62.0 : 48.0 + 6 * amount)
        .clamp(0.0, 62.0);
    final bodyWidth = height + math.max(0.0, width - 8 - height) * amount;
    final iconSize = math.min(height, (primary ? 28.0 : 22.0) + 2 * amount);
    final labelSpace = math.max(0.0, bodyWidth - iconSize - 26);
    final showLabel = ((labelSpace - 17) / 18).clamp(0.0, 1.0);
    final glyph = action
        .glyphs[(_reduce ? 0 : amount * (action.glyphs.length - 1)).round()];
    final lift = _reduce ? 0.0 : 4 * amount;

    return SizedBox(
      width: width,
      height: 62,
      child: Semantics(
        button: true,
        label: action.name,
        enabled: enabled,
        onTap: enabled ? () => widget.onAction(index) : null,
        excludeSemantics: true,
        child: Listener(
          behavior: HitTestBehavior.opaque,
          onPointerDown: (event) => _press(index, event, width),
          onPointerMove: _end,
          onPointerCancel: _end,
          onPointerUp: _end,
          child: Center(
            child: Transform.translate(
              offset: Offset(0, -lift),
              child: Opacity(
                opacity: enabled ? 1 : .38,
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    color: fill,
                    borderRadius: BorderRadius.circular(height / 2),
                    boxShadow: [
                      BoxShadow(
                        color: (amount > 0 ? ink : const Color(0xff000000))
                            .withValues(alpha: dark ? .04 : .07 + .06 * amount),
                        offset: Offset(0, 3 + lift),
                        blurRadius: 9 + lift,
                      ),
                    ],
                  ),
                  child: SizedBox(
                    key: ValueKey('face-$index'),
                    width: bodyWidth,
                    height: height,
                    child: Row(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        GlyphIcon(
                          glyph,
                          size: iconSize,
                          color: foreground,
                          fill: 1,
                        ),
                        if (showLabel > 0)
                          Opacity(
                            opacity: showLabel,
                            child: SizedBox(
                              width: labelSpace * showLabel,
                              child: FittedBox(
                                fit: BoxFit.scaleDown,
                                child: Padding(
                                  padding: const EdgeInsets.only(left: 6),
                                  child: Text(
                                    action.name,
                                    maxLines: 1,
                                    style: TextStyle(
                                      fontSize: 15,
                                      fontWeight: FontWeight.w600,
                                      color: foreground,
                                    ),
                                  ),
                                ),
                              ),
                            ),
                          ),
                      ],
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
