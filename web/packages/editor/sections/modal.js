// The page's one dialog (#modal): closing it, and the clean-up a dialog leaves for when it closes.
// Uses the page script's globals (cfg, $, h, t ...) by name until they move here too.

let onModalClose = null; // a dialog that has to clean up (the pairing code) sets this
function closeModal() {
  $('modal').hidden = true;
  const done = onModalClose; onModalClose = null;
  done?.();
}

$('modalClose').onclick = closeModal;

$('modal').onclick = (e) => { if (e.target.id === 'modal') closeModal(); };

document.addEventListener('keydown', (e) => { if (e.key === 'Escape' && !$('modal').hidden) closeModal(); });

// a dialog that has to clean up sets what runs when it closes (an imported binding cannot be assigned)
export const setOnModalClose = (fn) => { onModalClose = fn; };

// the page script and the other parts call these by name
Object.assign(globalThis, { closeModal });
