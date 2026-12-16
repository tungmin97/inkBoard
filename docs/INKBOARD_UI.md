# InkBoard UI guidelines

These guidelines define InkBoard’s visual and interaction standards for an Android e-ink screen that stays visible for long periods. Aim for a quiet editorial layout with a clear hierarchy and minimal ghosting after taps.

## Core principles

- Keep the design restrained, monochrome and high contrast. Use paper white, black ink, dark gray rules and very few light gray areas. Avoid gradients, shadows, blur and translucent overlays.
- Use a magazine-style layout. Give each page one clear title, one context label and one group of primary actions. Group content with white space and keep explanations brief.
- Favor static pages. Avoid continuous animation, automatic carousels, scrolling lists and drag feedback. Show state changes with a single clear local update.
- Make controls easy to tap. Give even text links generous touch targets. Keep Back, page controls and primary actions large enough to hit reliably.

## Layout

- Landscape is the primary layout. Use about `44dp` of horizontal padding in landscape and `22dp` in portrait.
- Use a consistent header with the brand or Back on the left, the page title in the center or on the left, and a short label or action on the right.
- Keep Home navigation on one level with `SENDER`, `APPS` and `MENU`. Keep frequent actions directly accessible on Home.
- Place the clock and motto at the visual center of Home, with a fixed 4 × 2 app grid below by default.
- Use dividers only at structural boundaries. Align them with the content on both sides and avoid decorative outer frames.

## Typography

- Use solid near-black text for body copy and actions. Emphasize important information in bold or heavy type. Avoid faint gray for essential information.
- Use uppercase with moderate letter spacing for short English labels. Avoid empty slogans.
- Include only the instructions needed to make a decision. Use direct status messages such as “Server running”, “Loading” and “Save failed”. Avoid abstract product statements.

## Controls

- Reserve solid black areas for primary actions and clear selections. Avoid repainting a large black area on every tap.
- Give ordinary options a paper-colored background and a thin black border. Use white on black for selected or emphasized items. Large light gray fills look dirty on e-ink.
- Avoid shadows, stacks of rounded cards and Material dialogs. Use full-page editors and apply settings that may trigger a system refresh when the user leaves.
- Keep the page structure and pagination controls visible during loading. Change only the status text. Avoid blank screens and animated spinners that hide controls.

## E-ink behavior

- Use manual page turns in the app drawer and icon picker. Avoid continuous scrolling.
- Leave full refreshes to system policy. Ordinary navigation should never request a full-screen refresh.
- Avoid ripples, scaling and transitions after taps. Limiting black-and-white changes on static pages helps control ghosting.
- Show errors as high-contrast text on the current page. Avoid black Toast messages. Keep the error in context so users can decide what to do next.

## SENDER

SENDER is a top-level Home action outside `MENU`. Opening it starts a temporary HTTP server. Returning to InkBoard stops the server. No persistent Service runs.

- Show only the service title, connection panel and instructions for stopping the service on the reader. Group the browser URL, port, status and QR code in one monochrome panel. Give the QR code pure black-and-white modules and a generous quiet zone without an extra decorative border.
- On the desktop web page, choose a destination on the reader first. The default is `Download/InkBoard`. Users can also select a detected public directory or enter a custom relative path. The server rejects directory traversal and protected `Android` directories.
- The page supports both “Choose files” and “Choose folder”. Folder selection uses the browser’s directory picker and sends `webkitRelativePath` to the reader as a path relative to the destination.
- Upload files in fixed-size chunks. The current default is `8 MB`, with automatic retries for failed chunks. The reader writes chunks at their respective offsets in temporary storage and publishes the file to `Download/InkBoard` by default only after all chunks arrive. This keeps incomplete large files out of user directories.
- Create directories only under the destination. The server sanitizes path separators, control characters and `..` to prevent traversal.
- Show progress as a single line of text without continuous animation. After upload, remind users to return to the reader and stop the service.

## Naming

- Match page titles to their entry points. Use short English names followed by a period, such as `SENDER.`, `MENU.` and `APPS.`. Explain the actual function in English.
