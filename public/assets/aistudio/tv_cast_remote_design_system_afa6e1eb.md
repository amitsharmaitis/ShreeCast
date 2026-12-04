---
name: "TV Cast & Remote"
description: "High-contrast dark-mode design system for a mobile TV casting and smart remote application."
---

## Overview

A sleek, high-contrast dark-mode utility interface built for effortless living-room TV control and wireless media casting. Pure OLED black (`#000000`) anchors the remote control and device discovery surfaces, while a deep midnight navy (`#0A0E17`) frames the casting dashboard. Tactile crimson-red, vibrant pink, and electric-blue accents guide primary actions without visual clutter.

## Colors

The palette pairs pure black and deep midnight navy surfaces with crisp white typography, crimson-red remote hardware controls, magenta-pink discovery icons, and a saturated blue gradient for screen mirroring.

```yaml
colors:
  surface-black: "#080B12"
  on-surface-black: "#FFFFFF"
  surface-navy: "#080B12"
  on-surface-navy: "#FFFFFF"
  surface-card: "#151A24"
  on-surface-card: "#FFFFFF"
  surface-elevated: "#202735"
  on-surface-elevated: "#FFFFFF"
  surface-nav: "#0E121B"
  on-surface-nav: "#FFFFFF"
  text-muted: "#A8B1C0"
  text-dim: "#7E8899"
  remote-red: "#D91E42"
  on-remote-red: "#FFFFFF"
  connect-pink: "#F52D72"
  mirror-blue: "#0668DC"
  on-mirror-blue: "#FFFFFF"
  mirror-blue-mid: "#0878F9"
  mirror-blue-bright: "#13C9E8"
  status-green: "#22C55E"
  icon-purple: "#A855F7"
  icon-teal: "#0D9488"
  icon-amber: "#F59E0B"
  icon-orange: "#EA580C"
  icon-lime: "#65A30D"
  grad-photos-from: "#4C1D95"
  grad-photos-to: "#9D174D"
  grad-videos-from: "#312E81"
  grad-videos-to: "#1E40AF"
  grad-camera-from: "#115E59"
  grad-camera-to: "#065F46"
  grad-slider-from: "#7C2D12"
  grad-slider-to: "#92400E"
  grad-online-from: "#9A3412"
  grad-online-to: "#9F1239"
  grad-web-from: "#14532D"
  grad-web-to: "#065F46"
  border-subtle: "#202735"
  border-hairline: "#202735"
```

## Typography

**Afacad Flux** gives display headings and device titles crisp geometric clarity, paired with **Instrument Sans** for highly legible button labels, descriptions, and status pills on mobile screens. **Source Code Pro** is reserved for numeric keypad indicators. Custom inline SVGs are used for all icons to preserve exact hardware remote and casting iconography.

```yaml
typography:
  display-lg:
    fontFamily: "Afacad Flux"
    fontSize: 34px
    fontWeight: 700
    lineHeight: 40px
    letterSpacing: -0.5px
  display-lg-mobile:
    fontFamily: "Afacad Flux"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 34px
    letterSpacing: -0.3px
  headline-lg:
    fontFamily: "Afacad Flux"
    fontSize: 28px
    fontWeight: 700
    lineHeight: 34px
    letterSpacing: -0.3px
  headline-md:
    fontFamily: "Afacad Flux"
    fontSize: 20px
    fontWeight: 700
    lineHeight: 26px
    letterSpacing: -0.2px
  title-lg:
    fontFamily: "Instrument Sans"
    fontSize: 18px
    fontWeight: 600
    lineHeight: 24px
  title-md:
    fontFamily: "Instrument Sans"
    fontSize: 16px
    fontWeight: 600
    lineHeight: 22px
  title-sm:
    fontFamily: "Instrument Sans"
    fontSize: 14px
    fontWeight: 600
    lineHeight: 20px
  body-md:
    fontFamily: "Instrument Sans"
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
  body-sm:
    fontFamily: "Instrument Sans"
    fontSize: 12px
    fontWeight: 400
    lineHeight: 16px
  label-lg:
    fontFamily: "Instrument Sans"
    fontSize: 14px
    fontWeight: 500
    lineHeight: 18px
  label-md:
    fontFamily: "Instrument Sans"
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
  label-sm:
    fontFamily: "Instrument Sans"
    fontSize: 11px
    fontWeight: 500
    lineHeight: 14px
  mono-sm:
    fontFamily: "Source Code Pro"
    fontSize: 12px
    fontWeight: 600
    lineHeight: 16px
```

## Layout & Spacing

Mobile-first single-column layout built on a 4px/8px spacing grid with 16px–20px horizontal page gutters. Cards and remote button clusters use 12px–16px gaps so touch targets remain comfortable and uncluttered.

```yaml
spacing:
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  xl: 20px
  2xl: 24px
  3xl: 32px
```

## Elevation & Depth

Depth is achieved through tonal contrast between pure black (`#000000`) or midnight navy (`#0A0E17`) backgrounds and dark charcoal card surfaces (`#18191D`), reinforced by crisp `1px` hairline borders (`#2A2C32`) rather than heavy drop shadows.

## Shapes

Generous rounded rectangles (`16px`–`18px`) define dashboard feature cards and the device list container, while remote controls use full-circle (`9999px`) and pill geometry.

```yaml
rounded:
  sm: 8px
  DEFAULT: 12px
  md: 16px
  lg: 20px
  full: 9999px
```

## Motion & Micro-interaction

Tactile, immediate feedback (`100ms` ease-out) on remote button presses and card taps, with subtle scale-down (`0.96`) on active press.

```yaml
motion:
  tap:
    duration: 100ms
    delay: 0ms
    timingFunction: ease-out
  panel-switch:
    duration: 200ms
    delay: 0ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
```

## Voice & Content Strategy

Direct, concise, and action-oriented. Card titles use short nouns (`Photos`, `Videos`, `Camera`), paired with one-line benefit descriptions (`Cast your favorite photos to TV`). Device names and connection states (`Connected`, `LG TV Remote 4324`) remain factual and scannable.

## Components

Component implementations live as individual HTML sticker sheet files in
`components/`. Each file contains the canonical, styled HTML components with
`<!-- COMPONENT: name -->` comment markers. Read each file before use.

- **Button** → `@components/button.html` — `button-primary`, `button-icon`, `button-with-icon`
- **Card** → `@components/card.html` — `card-elevated`, `card-action`, `card-interactive`, `card-interactive-2`
- **List** → `@components/list.html` — `list-single`, `list-two-line`, `list-leading-icon`, `list-trailing-action`, `list-interactive`, `list-interactive-2`
