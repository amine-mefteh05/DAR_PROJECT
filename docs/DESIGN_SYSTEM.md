# RESQNET design system

The operator console follows one visual language, implemented once: tokens and components in
[`resqnet.css`](../resqnet-console/src/main/resources/com/resqnet/console/css/resqnet.css), component
factories in [`Ui.java`](../resqnet-console/src/main/java/com/resqnet/console/ui/Ui.java), and the map
vocabulary in [`map.css`](../resqnet-console/src/main/resources/com/resqnet/console/map/map.css) /
[`map.js`](../resqnet-console/src/main/resources/com/resqnet/console/map/map.js). Pages contain no colour,
size or font values of their own.

## 1. Audit of the previous interface

| Problem | Example | Resolution |
|---|---|---|
| Colour used as decoration | Dark navy with blue, violet and teal accents; KPI icons in six coloured tiles; gradient logo and center markers | Neutral base; colour only for the five meanings below |
| Conflicting colour meanings | "Reported" status and "Critical" severity both red; "Low" severity and "Available" both green | Severity ramp red / amber / ochre / grey; green kept for availability |
| Card-on-card layouts | KPI cards, team cards, recommendation cards, cards inside cards | Panels with hairline rules, tables and lists; one figure strip |
| Technical vocabulary on operational screens | "updated live over JMS", "(CORBA)", "IIOP round trip", RMI/JMS/CORBA chips in the top bar | Plain language; one system status in operational terms; technology on *System monitoring* only |
| Metrics filling space | Six KPI tiles plus four charts on the overview | Six figures, each answering an operational question |
| Marketing-style sign-in | Gradient hero, slogan, feature bullets, technology badges | Statement of purpose, one documentary photograph, sign-in form |
| Effects | Pulsing incidents, blinking units, animated routes, page fades | Static, legible markers; motion only where it carries information |

## 2. Direction: "daylight operations"

Inspired by emergency-operations and aviation software and by Swiss information design:

- **Content first.** The map, the incident queue and the team list are the interface; chrome is quiet.
- **Colour means something, always the same thing.** If a colour appears, it is an alert, a state or an
  availability, never decoration.
- **Hierarchy through typography and rules,** not through boxes, gradients or shadows.
- **Plain operational language.** Operators read "Recommendations unavailable", not "CORBA DOWN".
- **Dense but calm.** Tables and lists show many items at once; whitespace separates groups, not items.

Why not blue? Blue dashboards are the generic default, and blue would compete with the meaning colours.
Why warm neutrals? A warm off-white reduces glare over long shifts compared with pure white, gives the
interface a printed, "operations paper" character, and keeps every meaning colour clearly visible. The
charcoal navigation rail frames the workspace firmly without competing with content.

## 3. Colour

### Neutrals

| Token | Value | Use |
|---|---|---|
| `-rq-paper` | `#f3f1ec` | Application background |
| `-rq-surface` | `#ffffff` | Panels, tables, dialogs |
| `-rq-surface-quiet` | `#f8f7f4` | Table and list headers, dialog footers |
| `-rq-surface-hover` / `-selected` | `#f2f0eb` / `#e9e6df` | Hover and selected rows (selected rows also get a 3 px graphite bar) |
| `-rq-line` / `-rq-line-strong` | `#e3dfd7` / `#cbc6bc` | Hairline rules; input and button borders |
| `-rq-ink` | `#1b1c1e` | Text, primary buttons, selection |
| `-rq-ink-2` | `#4b4e52` | Secondary text |
| `-rq-ink-3` | `#6b6e72` | Muted text, labels |
| `-rq-nav` | `#1d1e21` | Navigation rail |

### Meanings (the only other colours)

| Meaning | Fill / text | Used for |
|---|---|---|
| **Critical** (red) | `#b42318` / `#9b1c13` | Critical severity, unit unreachable ("Signal lost"), service down, destructive confirmations |
| **Attention** (amber) | `#c4620d` / `#8a4509` | High severity, *Awaiting dispatch*, *No team assigned*, degraded service, pending requests |
| **OK** (green) | `#2e7d4f` / `#22603c` | Team available, service operational, incident resolved, request accepted |
| **Committed** (graphite) | `#2b2d31` | Dispatched, en route, on scene: work in progress |
| **Neutral** (grey) | `#85878b`, `#a39f97` | Low severity, returning, out of service, closed |

Severity uses its own ramp so that it never collides with availability: **Critical** red, **High** amber,
**Moderate** ochre `#a98410`, **Low** grey. Every coloured mark is accompanied by a text label, so colour
is never the only carrier of information.

### Contrast (WCAG 2.1, computed)

| Pair | Ratio | Requirement |
|---|---|---|
| Text `#1b1c1e` on white | 17.1:1 | AA/AAA |
| Secondary `#4b4e52` on white | 8.4:1 | AA/AAA |
| Muted `#6b6e72` on white / on paper | 5.1:1 / 4.5:1 | AA |
| Critical text `#9b1c13`, attention text `#8a4509`, OK text `#22603c` on white | 8.2:1, 7.2:1, 7.5:1 | AA |
| White on primary button / on red confirmation | 17.1:1 / 6.6:1 | AA |
| Navigation text / group labels on charcoal | 13.8:1 / 5.0:1 | AA |
| Severity marks (moderate, low, amber) against white | 3.5:1, 3.6:1, 4.1:1 | 3:1 for graphical objects |

## 4. Typography

**Inter** (Regular, Medium, SemiBold, Bold) for the interface: a neutral grotesque drawn for screens, in
the Swiss tradition. **JetBrains Mono** for identifiers, times and figures in tables (incident and team
codes, sequence numbers, latencies), so that codes are unambiguous and columns align. Both are bundled
(SIL Open Font License).

| Role | Size / face | Example |
|---|---|---|
| Page title | 19 px SemiBold | "Resource allocation" |
| Large title | 16 px SemiBold | Incident title in a details pane |
| Section title | 13.5 px SemiBold | Panel headings |
| Body | 13 px Regular | Table content, forms |
| Small / extra small | 12 px / 11 px | Secondary lines, metadata |
| Overline | 10.5 px SemiBold, uppercase | Table headers, group labels, legends |
| Figure | 26 px Medium (unit 13 px) | Overview figures |
| Identifier | 12 px JetBrains Mono | `INC-2026-0107`, `FIR-02` |

JavaFX distinguishes only regular and bold within a family, so weights are selected by face name
(`"Inter SemiBold"`, `"Inter Medium"`) in the stylesheet. Bold is reserved for the brand name; emphasis
uses SemiBold.

## 5. Space, size and layout

- 4 px base unit; steps 4, 8, 12, 16, 20, 24. Page padding 24 px; 20 px between panels.
- Controls: 32 px high (26 px "small"); table rows 50 px (40 px compact); navigation items 34 px.
- Shell: navigation rail 224 px; top bar 64 px; minimum window 1200 × 760; default 1440 × 900.
- Responsive rules, verified at 1200 × 760, 1440 × 900 and 1920 × 1080:
  - Overview: below 1100 px of page width the six figures wrap on two rows of three, and the columns stack
    in order of importance (incidents, then map and resources side by side, then activity); the right
    column is 36 % of the width otherwise.
  - Incidents: opening the details pane hides secondary columns (location, teams, reported, center), and
    the toolbar wraps.
  - Tables never scroll horizontally at the minimum size; long texts end with an ellipsis and keep a
    tooltip where useful.

## 6. Components

| Component | Definition |
|---|---|
| **Panel** | White surface, 1 px `-rq-line` border, 3 px radius; header with title, optional subtitle and actions, separated by a rule |
| **Figure strip** | One bordered strip of figures separated by vertical rules: label, value (+ unit), short note whose colour carries a meaning |
| **List row** | 10 × 16 px padding, bottom rule; optional full-height 3 px severity bar on the left; hover tint; selected = graphite bar + tint |
| **Table** | Uppercase 10.5 px headers on the quiet surface, 50 px rows, no zebra striping, no vertical lines; not sortable (ordering is operational: priority, then severity, then time) |
| **Buttons** | *Primary* graphite (one per view or row); *Secondary* white outlined; *Ghost* text only; *Danger* red outline (proposing a destructive action); *Danger primary* red fill (confirming it in a dialog); *Small* 26 px variant; *Icon* buttons with tooltips |
| **Segmented control** | Bordered group of options with live counts, the selected option in graphite (incident scopes, team groups, journal levels, severity in the report form) |
| **Forms** | Label above the field (12 px SemiBold), hint below, inline error in red; invalid fields use the AtlantaFX *danger* state; validation happens on submit and again on the server |
| **Status indicator** | 8 px dot + label in plain words; attention and critical labels in SemiBold colour |
| **Severity mark** | 10 px square + label; same ramp on the map |
| **Tag** | Bordered 11 px label for metadata (center codes, "Mutual aid", "Your center") |
| **Notice** | Tinted, bordered message with icon: critical, attention, OK or neutral |
| **Empty state** | Centred title and one sentence explaining what will appear and why |
| **Toast / notification list** | White panel with a 3 px bar in the level colour; critical toasts stay 10 s, others 6 s; at most 4 at once |
| **Dialog** | Title, description, body, and a footer of right-aligned actions on the quiet surface |
| **Map markers** | Incidents: circles by severity, dashed ring when no team is assigned, black tag with the priority rank. Teams: rounded squares, green available, graphite committed, outlined returning, light grey out of service, red signal lost. Centers: black squares with their code. Routes: dashed graphite lines |

## 7. Vocabulary

| Concept | Wording used everywhere |
|---|---|
| Incident statuses | Awaiting dispatch · Dispatched · On scene · Resolved · Closed · Cancelled |
| Team statuses | Available · En route · On scene · Returning to base · Out of service |
| Team groups | Needs attention · Available · Committed · Unavailable |
| Radio link | Online · Signal lost · No signal yet |
| Services | Operational · Degraded · Down |
| Main actions | Report incident · Allocate · Dispatch · Request aid · Recall · Update status · Add note |

"Incident" is the record; "team" is the crew; "unit" is the team's vehicle and radio in the field.

## 8. Icons, borders, elevation, motion

- **Icons:** Material Design Icons (outline style) through Ikonli, 15 to 17 px, graphite. Only where they
  identify something (incident category, team type, navigation) or label an action; never decorative.
- **Borders:** 1 px hairlines; radius 3 px for panels and controls, 2 px for tags.
- **Elevation:** none for content. Shadows only for what floats above it: dialogs, popovers, toasts and map
  overlays.
- **Motion:** units glide between their reported positions on the map (it shows movement), toasts fade
  out, dialogs use the standard modal transition. No pulsing, blinking, animated dashes or page fades.

## 9. Imagery

Photographs are used only where they add context without competing with operational data: one supplied
photograph on the sign-in screen, at its natural aspect ratio, framed, with a caption, never behind text.
The selection and the reasons for each supplied image are in
[DESIGN_ASSET_INVENTORY.md](DESIGN_ASSET_INVENTORY.md).
