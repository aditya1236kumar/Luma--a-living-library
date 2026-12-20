# Luma design guide

The Phase 2 web client is built around a reader browsing an independent bookstore. The masthead uses the lowercase Luma wordmark and star. The day and night landscapes frame the search form. The covers provide the strongest color on the page.

## Interface foundations

- [Tokens](../frontend/src/styles.css) define paper, surface, pine, sage, ink, line, gold, semantic actions and focus colors. The theme is applied to the app so dialogs inherit the reader's choice. Gold is used for decorative details.
- Source Serif 4 gives headings and bylines a distinct editorial voice. DM Sans carries controls and longer descriptions. Headings scale with the viewport. The body starts at 1rem. Spacing steps are 8, 16, 24 and 32 pixels, with fluid section and gutter sizes.
- [Primitives](../frontend/src/components/Primitives.tsx) share buttons, labeled native selects, native modal dialogs, page headings and empty states. The [layout](../frontend/src/layouts/LibraryLayout.tsx) includes a skip link, route focus, keyboard dismissal and compact navigation.
- [Catalog components](../frontend/src/features/catalog/Books.tsx) handle loading, unavailable data, empty shelves, cover fallbacks and reading actions. Use [catalog styles](../frontend/src/styles/catalog.css) for grids and the scrollable shelf. Columns scale from two to six. Below 741px the illustration moves under the search field.
- Motion uses CSS for short route entrances, cover elevation and shelf scrolling. Either the operating system or the reader can disable it. A separate animation runtime was unnecessary for these interactions.

## Data boundaries

The [curated collection](../frontend/public/catalog.json) contains real books and original short summaries. The separate collection page searches this file. Explore uses [live search and work details](discovery.md) for submitted searches and filters. Curated shelves appear only in editorial browsing views. Its 13-digit ISBN identifies a specific edition and links to [Open Library](https://openlibrary.org/). A year describes the work's first publication where available. Jacket images in [covers](../frontend/public/covers/) were retrieved from Penguin Random House by ISBN using `https://images.penguinrandomhouse.com/cover/450jpg/{isbn}`. They belong to their respective rights holders.

TanStack Query loads the collection and session. The URL holds filters, ordering and pagination. Each live query has its own cache key and abort signal. Text labels identify provider and cache status. Missing artwork falls back to the title. The `luma.reader.v1` key contains browser preferences and guest records. Signed-in shelves use a separate memory cache scoped by account and backed by PostgreSQL. Sign-out clears private queries. Profile, Ask and Documents require a session. Signed-in readers can [upload text-based files](ingestion.md). [Document research](research.md) requires configured model providers. See [account flows](authentication.md).

## Review checklist

1. Search for a title, filter by genre, sort, reload, clear a no-match query and use Back. Block `catalog.json` to check failure handling, unblock it and use Try again.
2. From the keyboard open a bookmark, use Escape and verify focus returns. Add a book to Reading, set progress, reload, move to Finished and confirm removal. Check counts after each change.
3. Open the compact menu with Enter, close it with Escape and follow a link using Tab. Check light and dark modes, reduced motion and a long profile name. Verify 320px reflow and wide desktop views.
4. Inspect each route with an accessibility scanner. Automated checks supplement manual focus, zoom and assistive technology review.

## Illustration provenance

The built-in imagegen tool produced both illustrations. The project uses WebP versions of the selected outputs.

### [Daylight](../frontend/src/assets/reading-valley.webp)

Create a single beautiful panoramic editorial illustration asset, a wide 2.4:1 landscape (as wide as possible), for the hero of an independent literary bookstore called Luma. Just the illustration itself, no text, no branding, no border, no mockup. Art direction: very fine vintage engraved illustration in deep forest-green ink, with delicate crosshatching, rich dense stippling, muted sage-green hills and warm ivory negative space on smooth pale ivory paper. A modern heirloom bookplate. Restrained palette, the only other color is a single flat muted old gold sun disk suspended in the ivory sky. Composition: At the far right a large gorgeous detailed gnarled deciduous tree reaching in from the right edge, arching its spreading foliage across upper right, on a hillside high above a sweeping valley. Under the tree, at 75 percent across and 70 percent down the frame, a small but CLEARLY VISIBLE solitary person in a dark green sweater and light trousers sits comfortably in profile reading an open book, leaning back against the trunk, legs bent extending out to the left, facing the sun. On the hillside, finely engraved grasses and little wildflowers. To the left and behind them a poetic vista of misty layered pine-covered mountain ridges with an ivory river winding off into the distance, a few tiny birds in flight near the gold sun at 55 percent across. Strong dark green foreground etching across lower right dissolving naturally into delicate light sage marks and finally blank ivory paper at far left. LEFT QUARTER should be pale and almost completely EMPTY so it can fade seamlessly into a cream paper background. Bold dark etched tree canopy in top right, almost blank sky left of tree. Let the tree extend to right edge and foreground extend to bottom. Beautiful intricate antique print quality, airy sophisticated composition. No lettering, no text, no frames, no icons or UI.

### [Moonlight](../frontend/src/assets/moonlit-valley.webp)

Edit this landscape illustration into a beautiful true night-time companion piece, the same ultrawide 2.4:1 ratio. Preserve every subject, exact framing and positions, detailed engraved linework, the tree, book, seated reader and valley, but relight everything as a vintage editorial nocturne. The sky and the left quarter must be a solid very dark, deep pine green close to #142921, with just a few tiny faint stars near the warm gold full moon that replaces the sun. Leave the leftmost 25% completely empty, dark pine green for seamless blending. The dark silhouettes of the foreground tree and the reader are picked out by soft sage, cream and muted gold moonlight rim highlights, a fine sliver of reflected warm gold on the open book, a dark head of hair. Gentle layered misty mountains and a river picked out by luminous muted sage. A calm elegant palette with deep shadows and a few golden glints, no bright white areas. Keep lights and shadows physically believable, no inverted or negative effect. No text.
