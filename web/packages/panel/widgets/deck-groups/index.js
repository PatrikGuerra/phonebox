// controls-1: moved out of widgets/controls.js as it was (V2c of android-legacy/docs/plano-vite.md).
import { groups, registerDeckWidget } from '../controls.js';

for (const type of Object.keys(groups)) registerDeckWidget(type, type.split('-').map(s => s[0].toUpperCase() + s.slice(1)).join(' '));
