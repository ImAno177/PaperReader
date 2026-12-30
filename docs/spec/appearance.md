# Appearance

## App language

App language is the first row of Settings > Appearance. Its supporting line names the current choice. The
list starts with Default, which follows the system language, then lists every locale generated from the
`values-<tag>/` folders. Each locale shows its own name, with its name in the current language underneath.
Choosing a row applies it at once. Dates, times, relative times, and file sizes follow the app language. BibTeX, RIS, and
backups do not change with it.

## Visual preset

Appearance sets the visual preset and System, Light, or Dark mode independently. Warm paper is the default
preset. Its neutrals are warm and low in chroma, so color belongs to content.

- Neutrals are defined in OKLCH and converted to sRGB by `ui/theme/Oklch.kt`. Light paper is
  `oklch(97.5% .012 85)` with ink `oklch(26% .02 55)`. Dark paper is `oklch(20.5% .012 60)` with ink
  `oklch(94% .01 85)`.
- Selected tabs, chips, and the primary action use an ink fill with paper-colored text. The selected tab
  remains distinct when large text settings hide the labels. Raised surfaces separate controls from the page.
- Corners are 14 dp. Screens use 24 dp side margins and 32 dp between sections.
- Paper titles use Fraunces. Interface text, including Stats totals, uses Figtree.
- Research-field colors are planned, and no screen uses them yet. `ui/model/ResearchField.kt` maps arXiv
  categories and subject names to ten fields, each with one hue. A paper without a known subject has no
  field color. The app never guesses one. `OklchTest` checks each field's container, text, progress track,
  and label at 4.5:1 contrast in both modes.
- The reader uses the `reader_warm_*` color resources, checked by `PaperThemeContrastTest`.

For community themes with zero border width, selected tabs, chips, and segments use the theme's ink
and surface colors when the primary container has less than 3:1 contrast against the surface.

The Neobrutalism preset is a flat, warm paper variant. It has no offset shadows.

- Corners are 12 dp. Outlines are 2 dp.
- Text is DM Sans with its optical-size axis set to 14. Body weight is 500, and headings are 700.
- Orange marks the main call to action, such as Read, and in-progress or new states, such as a running
  download or unread saved-search results. Orange text is always ink.
- Sun yellow marks selected navigation items, filters, segmented choices, and the text highlight.
- Sky blue marks informational badges, such as unread papers and highlight counts.
- Accents too light to read as text fall back to ink for labels, icons, progress, and focus outlines.
- Reader links use a darker rust, which is peach in dark mode.

| Role | Light | Dark |
| --- | --- | --- |
| Paper | Cream `#FFF4DD` | Near-black `#15110C` |
| Cards | Off-white `#FFFDF7` | Brown `#241E18` |
| Ink (text and 2 dp outlines) | Warm brown-black `#26201A` | Cream |
| Orange | `#FF5C2B` | Darker orange |
| Sun yellow | `#FFD84D` | Darker sun yellow |
| Sky blue | `#A5DCFF` | Darker sky blue |
| Outlines on fields and buttons | Ink | Muted cream, for 3:1 boundary contrast |
| Reader link | Rust `#8B3D1F` | Peach |

`PaperThemeContrastTest` enforces WCAG AA in both modes: 4.5:1 for text and 3:1 for component outlines. It
covers the Compose tokens and the reader's `reader_neo_*` color resources.

Five more built-in themes (ocean, forest, violet, rose, and sunset) add accents. The Neobrutalism type scale
never overrides community typography. Community themes are described in
[EXTENSIONS.md](../EXTENSIONS.md#theme-extensions). The legacy `DOODLE` decoration stays readable for binary
compatibility but is not a built-in preset. Empty-state headlines are unframed and use an accessible accent.
