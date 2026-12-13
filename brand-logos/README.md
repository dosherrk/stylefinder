# Verified brand-logo assets

The feature places 16 catalog brands as standalone marks in two straight vertical columns centered within the side gutters. The text-only labels for Dior Homme and Comme des Garçons Homme are omitted from this constellation; the next-ranked brands DC Shoes and Racer Worldwide fill those slots. Left/right marks share aligned horizontal rows. On desktop, each mark is anchored to its own document position (not fixed to the viewport); after the first scroll, each aligned left/right pair fades and sharpens as it scales up and slides in when its row reaches the inner viewport zone; before that row reaches the opposite edge, both marks fade, blur, shrink, and slide back toward their respective edges. Scrolling back into the row brings the pair in again. On smaller screens, marks remain individual and unboxed in a compact in-flow grid. Each page embeds the corresponding local file as a `data:` image, so the graphic marks do not depend on a network request. Verified marks have no duplicate visible caption; accessible brand names remain available to screen readers. If Six Was Nine stays text-only, but uses a larger typographic treatment.

## Assets in use

| Brand | File | Source / note |
| --- | --- | --- |
| Maison Margiela | `maison-margiela.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Maison_Margiela_logo.svg); source listed as maisonmargiela.com. |
| Rick Owens | `rick-owens.svg` | Existing verified local asset; unchanged. |
| Racer Worldwide | `racer-worldwide.svg` | Wordmark from the header of the [official Racer Worldwide site](https://www.racerworldwide.net/). |
| Balenciaga | `balenciaga.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Balenciaga_Logo.svg); source is a Dover Street Market PDF. |
| Dolce & Gabbana | `dolce-gabbana.svg` | Existing verified local white wordmark; unchanged. |
| Jean Paul Gaultier | `jean-paul-gaultier.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Jean_Paul_Gaultier_logo.svg); stacked wordmark. |
| Supreme | `supreme.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Supreme_Logo.svg); the red box mark is kept in its original colors. |
| adidas | `adidas-2022.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Adidas_2022_logo.svg); this file is the three-stripe symbol only, not the wordmark. |
| Chrome Hearts | `chrome-hearts.svg` | Wordmark asset referenced by the [official Chrome Hearts site stylesheet](https://www.chromehearts.com/on/demandware.static/Sites-ChromeHearts-Site/-/en_US/v1797176160418/css/global.css). |
| DC Shoes | `dc-shoes.png` | White emblem from the header of the [official DC Shoes site](https://www.dcshoes.com/). |
| Dior | `dior-2022.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Dior_Logo_2022.svg); source listed as Dior.com. Used for the catalog brand “Dior” only. |
| Shine Luxury Studios | `shine-luxury-studios.png` | Header mark from the brand's [shinelux.eu site](https://shinelux.eu/); the artwork uses the shorter “SHINE LUX” wordmark. |
| Undercover | `undercover.svg` | Existing verified local asset; unchanged. |
| Acne Studios | `acne-studios.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Acne_Studios_Logo.svg); source listed as an Acne Studios CDN asset. |
| Comme des Garçons | `comme-des-garcons.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Comme_des_Garcons_logo.svg); source listed as comme-des-garcons.com. Used for the general brand only. |

The Commons pages describe these text-based marks as public domain for copyright purposes; they also warn that trademarks and other restrictions may still apply. Brand names and marks remain the property of their respective owners.

## Text-only fallback and omitted sublabels

**If Six Was Nine** has no isolated, verified logo file, so it remains a larger typographic text mark. The [CIRCUS by MANIAC If Six Was Nine page](https://circusbymaniac.shop/pages/ifsixwasnine) confirms the store, but no standalone asset was found; a similarly named third-party site was not treated as authoritative.

**Dior Homme** and **Comme des Garçons Homme** are omitted from the floating constellation and replaced with the next-ranked catalog brands, DC Shoes and Racer Worldwide. Dior's official [Dior Homme Intense page](https://www.dior.com/en_us/beauty/products/dior-homme-intense-Y0479201.html) shows the sublabel on a product, but the shared DIOR wordmark is not assigned to it. Likewise, the separate Comme des Garçons Homme lettering seen in product photography is not an isolated, verified logo; the general Comme des Garçons wordmark is not assigned to that sublabel. Their actual catalog entries and names remain unchanged.

## Rendering

Monochrome dark marks are displayed in white directly on the page, with no badge, border, or background. The Supreme box remains colored; Dolce & Gabbana and DC Shoes' supplied white marks remain white. Verified marks appear without duplicate captions; only If Six Was Nine uses a larger text fallback. The logo map, reversible viewport-triggered left/right reveal, page-anchored positions, responsive layout, and fallback behavior are covered by `catalog/test_engines.cjs` for both `index.html` and `site/index.html`.
