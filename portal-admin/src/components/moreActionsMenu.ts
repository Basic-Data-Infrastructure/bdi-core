import type { InjectionKey, Ref } from 'vue'

/**
 * Which existing look a {@link MoreActionsMenu} keeps — the menu shares behaviour, not a new
 * design: `header` beside a detail page's status chip, `document-row` on a request's document
 * row, `queue-row` at the end of a Requests-queue row.
 */
export type MoreActionsVariant = 'header' | 'document-row' | 'queue-row'

/** Every class one variant needs, for the menu and its items alike. */
export interface MoreActionsLook {
  /** The trigger+panel wrapper. Empty for `queue-row`: its panel is placed against the queue row. */
  root: string
  trigger: string
  panel: string
  /** An item's box, without its display. */
  item: string
  /** An item's display when it has no hint; a hinted item always stacks its two lines. */
  itemDisplay: string
  /** A neutral item's label weight. */
  neutralWeight: string
}

/** A hinted item stacks label over hint, whatever the variant. */
export const HINTED_ITEM_DISPLAY = 'flex flex-col gap-[2px]'

export const MORE_ACTIONS_LOOKS: Record<MoreActionsVariant, MoreActionsLook> = {
  header: {
    root: 'relative shrink-0',
    trigger:
      'flex h-9 w-9 cursor-pointer items-center justify-center rounded-control border border-line-strong bg-white text-[15px] font-bold text-ink-secondary',
    panel:
      'absolute right-0 top-[42px] z-10 flex w-[240px] flex-col rounded-row border border-line bg-white p-[6px] shadow-lg',
    item: 'cursor-pointer rounded-icon px-3 py-[9px] text-left',
    itemDisplay: HINTED_ITEM_DISPLAY,
    neutralWeight: 'font-medium',
  },
  'document-row': {
    root: 'relative shrink-0',
    trigger:
      'flex h-[32px] w-[32px] cursor-pointer items-center justify-center rounded-icon border border-line text-[13px] font-bold text-ink-secondary',
    panel:
      'absolute right-0 top-[32px] z-10 flex w-[190px] flex-col rounded-row border border-line bg-white p-[6px] shadow-lg',
    item: 'cursor-pointer rounded-icon px-3 py-[7px] text-left',
    itemDisplay: '',
    neutralWeight: 'font-medium',
  },
  'queue-row': {
    root: '',
    trigger: 'flex h-8 w-8 cursor-pointer items-center justify-center rounded-full text-ink-secondary hover:bg-canvas',
    // Inset like the other two: the panel pads its items, so a hovered item reads as a rounded block, not a stripe.
    panel: 'absolute right-5 top-[52px] z-10 w-[180px] rounded-row border border-line bg-white p-1.5 shadow-lg',
    item: 'w-full cursor-pointer rounded-icon px-3 py-2 text-left',
    itemDisplay: 'block',
    neutralWeight: '',
  },
}

/** What a {@link MoreActionsItem} needs from the menu it sits in. */
export interface MoreActionsContext {
  /** Live, so an item follows a menu whose variant changes after it rendered. */
  variant: Readonly<Ref<MoreActionsVariant>>
  /**
   * Closes the menu and puts focus back on its trigger. An item calls it before reporting the
   * choice, so a dialog the choice opens returns focus to the trigger when it closes.
   */
  closeAndRefocus: () => void
}

export const MORE_ACTIONS: InjectionKey<MoreActionsContext> = Symbol('moreActions')
