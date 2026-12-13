# PhotoDrift artwork

The native controls and Flutter dock use Phosphor Fill and Bold paths from
[@phosphor-icons/core 2.1.1](https://github.com/phosphor-icons/core).
PhotoDrift adapts these paths for interactive motion, including a hinged bin lid.
The generator uses Morphicons 2.0.2 for path correspondence and interpolation.
Their MIT notices are distributed in `app/src/main/assets/licenses/`.

The adaptive launcher artwork is original to PhotoDrift.

## Motion

PhotoSheet and PlatterMotion adapt the popup trajectory, timing and corner response
from [prism_ui popup.dart](https://github.com/chen08209/prism_ui/blob/63450c0ac0e8e1b2c0f3ed4ad7926dc94e083185/lib/popup.dart)
by chen08209 (GPL-3.0) to Android Canvas and ValueAnimator.
