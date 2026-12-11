import { definePreset } from '@primeuix/themes'
import Aura from '@primeuix/themes/aura'

/**
 * ASR portal theme preset, translated once from the Claude Design export
 * (asr-participant-portal/design/2026-07-15-onboarding, "Tweakable theme" block:
 * accent Indigo #2f3ee0, surface Cool grey #f7f8fa, corners Rounded).
 *
 * The portal ships a single fixed scheme exactly as designed — light content
 * surfaces with a dark sidebar zone (see the Tailwind `sidebar-*` tokens in
 * tokens.css, next to this file); there is no user-facing light/dark toggle (ADR-00028,
 * design/DESIGN-FEEDBACK.md).
 */

/** Indigo ramp anchored on the design accent #2f3ee0 (slot 600). */
const asrIndigo = {
  50: '#eef0fe', // design --accent-soft
  100: '#dfe3fd',
  200: '#c3cafb',
  300: '#a3adf8',
  400: '#7a86f2',
  500: '#4553e8',
  600: '#2f3ee0', // design --accent
  700: '#2732bd',
  800: '#212a97',
  900: '#1e2678',
  950: '#131740',
} as const

/**
 * Design neutrals mapped onto the Aura surface ramp: canvas #f7f8fa, card
 * white, border steps #f1f2f5/#eceef2/#d8dbe2, ink steps #8b909e → #2b2f3a,
 * and the sidebar darks #23252e/#14161c at the deep end.
 */
const asrSurface = {
  0: '#ffffff',
  50: '#f7f8fa',
  100: '#f1f2f5',
  200: '#eceef2',
  300: '#d8dbe2',
  400: '#8b909e',
  500: '#6d7280',
  600: '#667085',
  700: '#565a68',
  800: '#2b2f3a',
  900: '#23252e',
  950: '#14161c',
} as const

export const AsrPreset = definePreset(Aura, {
  primitive: {
    // The same radii as tokens.css's semantic tokens, which sit on Tailwind's
    // scale: controls 8px, cards 12px, modals 16px. Aura reads md for form
    // fields and xl for modals, so those carry the control and modal values.
    borderRadius: {
      none: '0',
      xs: '4px',
      sm: '6px',
      md: '8px',
      lg: '12px',
      xl: '16px',
      icon: '8px',
      tile: '8px',
      row: '12px',
      card: '12px',
      modal: '16px',
    },
    indigo: asrIndigo,
  },
  semantic: {
    primary: {
      50: '{indigo.50}',
      100: '{indigo.100}',
      200: '{indigo.200}',
      300: '{indigo.300}',
      400: '{indigo.400}',
      500: '{indigo.500}',
      600: '{indigo.600}',
      700: '{indigo.700}',
      800: '{indigo.800}',
      900: '{indigo.900}',
      950: '{indigo.950}',
    },
    focusRing: {
      width: '2px',
      style: 'solid',
      color: '{primary.600}',
      offset: '1px',
    },
    colorScheme: {
      light: {
        surface: asrSurface,
        primary: {
          color: '{primary.600}',
          contrastColor: '#ffffff',
          hoverColor: '{primary.700}',
          activeColor: '{primary.800}',
        },
        highlight: {
          background: '{primary.50}',
          focusBackground: '{primary.100}',
          color: '{primary.600}',
          focusColor: '{primary.700}',
        },
      },
    },
  },
})
