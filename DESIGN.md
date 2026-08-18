---
name: NexusHub Workspace Design System
description: Sleek, ergonomic dark-mode workspace design system for real-time collaboration.
colors:
  primary: "#6366f1"
  neutral-bg: "#090a0d"
  neutral-surface: "#12141a"
  neutral-border: "rgba(255, 255, 255, 0.08)"
  neutral-text: "#ffffff"
  neutral-text-muted: "rgba(255, 255, 255, 0.6)"
typography:
  display:
    fontFamily: "Geist Sans, system-ui, sans-serif"
    fontSize: "2.25rem"
    fontWeight: 700
    lineHeight: "1.2"
    letterSpacing: "-0.04em"
  headline:
    fontFamily: "Geist Sans, system-ui, sans-serif"
    fontSize: "1.5rem"
    fontWeight: 600
    lineHeight: "1.3"
    letterSpacing: "-0.04em"
  body:
    fontFamily: "Geist Sans, system-ui, sans-serif"
    fontSize: "0.9375rem"
    fontWeight: 400
    lineHeight: "1.5"
rounded:
  sm: "6px"
  md: "10px"
  lg: "16px"
  full: "9999px"
spacing:
  xs: "4px"
  sm: "8px"
  md: "16px"
  lg: "24px"
  xl: "32px"
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.neutral-text}"
    rounded: "{rounded.sm}"
    padding: "10px 20px"
---

# Design System: NexusHub Workspace

## Overview

**Creative North Star: "The Modern Control Room"**

NexusHub is a high-density, ultra-responsive real-time workspace designed for team messaging, channel coordination, and administrative control. The system prioritizes immediate visual clarity, low cognitive eye fatigue, and rapid scanability across channels, member lists, and settings drawers.

Key Characteristics:
- Sleek dark-mode aesthetic with deep obsidian background `#090a0d`.
- Subdued surface contrast using translucent borders (`rgba(255,255,255,0.08)`) over heavy solids.
- Ultra-thin custom scrollbars and smooth micro-interactions.
- Tight typography hierarchy with Geist Sans, negative letter spacing on headings (`-0.04em`).

## Colors

The palette uses an immersive dark canvas with vibrant indigo accent highlights for active states and action triggers.

### Primary
- **Indigo Pulse** (`#6366f1` / `oklch(60% 0.22 270)`): Primary active channel indicator, primary action buttons, and active tabs.

### Neutral
- **Deep Obsidian** (`#090a0d`): Main viewport and canvas background.
- **Surface Elevation** (`#12141a`): Sidebar, card containers, dialog modals, and panel drawers.
- **Border Subtle** (`rgba(255, 255, 255, 0.08)`): Divider lines, input field strokes, and card outlines.
- **Pure White** (`#ffffff`): Primary text headlines, active icon strokes, and high-emphasis labels.
- **Muted Text** (`rgba(255, 255, 255, 0.6)`): Secondary descriptions, message timestamps, and inactive channel names.

### Named Rules
**The 10% Accent Rule.** Indigo accent `#6366f1` is reserved strictly for interactive focus, active states, and primary submit triggers. It covers less than 10% of any viewport.

## Typography

**Display Font:** Geist Sans (fallback to Arial, Helvetica, system-ui)  
**Body Font:** Geist Sans  
**Mono Font:** Geist Mono  

### Hierarchy
- **Display** (700, 2.25rem, 1.2): Main view titles and onboarding headers.
- **Headline** (600, 1.5rem, 1.3): Section headers, modal titles, settings drawer titles.
- **Title** (600, 1.125rem, 1.4): Channel headers, group card titles, member display names.
- **Body** (400, 0.9375rem, 1.5): Chat message text, settings descriptions, input labels. Max line length 75ch.
- **Label** (500, 0.75rem, 1.4): Timestamps, badge counts, status tags.

## Layout

- **Sidebar & Main Canvas Grid**: Fixed-width collapsible navigation sidebar (240px - 280px) coupled with a fluid responsive main content pane.
- **Density**: Medium-high density tailored for chat lists and dashboard tables without feeling crowded.
- **Spacing Rhythm**: Multiples of 4px and 8px (`gap-2`, `gap-4`, `p-4`, `p-6`).

## Elevation & Depth

**The Layered Glass Rule.** Surfaces are flat by default with subtle background translucency and 1px border strokes (`rgba(255,255,255,0.08)`). Drop shadows are minimal and reserved for elevated dropdown menus and floating modals (`0 20px 25px -5px rgba(0,0,0,0.5)`).

## Shapes

- **Corner Radius**: 6px (`rounded-md`) for buttons and inputs; 10px (`rounded-xl`) for cards and modals; 9999px (`rounded-full`) for avatars and status pills.
- **Border Strokes**: 1px solid translucent borders for container definition.

## Components

### Buttons
- **Shape:** Gently rounded (6px radius)
- **Primary:** Background `#6366f1`, text `#ffffff`, hover transition with slight brightness lift.
- **Secondary / Ghost:** Translucent background (`rgba(255,255,255,0.05)`), border `1px solid rgba(255,255,255,0.1)`, text `#ffffff`.

### Inputs / Fields
- **Style:** Translucent dark background, subtle 1px border stroke.
- **Focus:** 1px stroke shift to `#6366f1` with subtle glow ring.

### Cards / Containers
- **Corner Style:** 10px radius
- **Background:** `#12141a`
- **Border:** `1px solid rgba(255, 255, 255, 0.08)`

## Do's and Don'ts

### Do:
- **Do** maintain dark obsidian canvas (`#090a0d`) for high visual comfort during extended chat sessions.
- **Do** use negative letter-spacing (`-0.04em`) on all headings (`h1` - `h4`).
- **Do** include skeleton loaders or subtle spinner indicators for async data fetches.

### Don't:
- **Don't** use pure un-tinted gray text on colored backgrounds.
- **Don't** wrap every section in heavy nested card boxes. Use clean vertical rhythm and subtle borders instead.
- **Don't** use bright jarring gradients; keep accents purposeful and restrained.
