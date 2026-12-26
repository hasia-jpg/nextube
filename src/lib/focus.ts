/**
 * Moves the keyboard and screen reader to the start of the screen's content. Used when a screen opens, and
 * when the button someone pressed is gone afterwards, which would otherwise send them back to the top.
 */
export function focusMain(): void {
  document.getElementById('main')?.focus({ preventScroll: true });
}
