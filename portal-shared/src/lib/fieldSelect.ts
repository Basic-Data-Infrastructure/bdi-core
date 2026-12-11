/**
 * Pass-through classes that make a PrimeVue `Select` used as a form field look like the native
 * `<input>`/`<select>` fields beside it. The form's field class goes on `pt.root` and already carries
 * the field's height, border and horizontal padding; these size the inner parts to match.
 *
 * PrimeVue's own `.p-select-label` hard-codes `font-size: 1rem` and adds its own padding, and the
 * theme preset has no token for that font size, so the preset cannot fix it — these utility classes
 * can, because the `primevue` CSS layer sits below Tailwind's utilities.
 */
export const FIELD_SELECT_PT = {
  /** No padding of its own (the root has it), the field text size, centred in the fixed-height root. */
  label: 'self-center p-0 text-body',
  /** The chevron hugs the root's padding edge, where a native select draws its arrow. */
  dropdown: 'w-auto',
} as const
