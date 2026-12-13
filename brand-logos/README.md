# Verified brand-logo assets

The feature places the 16 most common catalog brands as larger standalone marks in two straight vertical columns in the side gutters, one column at each screen edge. Left/right marks share aligned horizontal rows. On desktop, each mark is anchored to its own document position (not fixed to the viewport); the first row waits until the visitor has scrolled a little, then marks softly fade and slide in from their corresponding edge as they approach, staying visible afterward. On smaller screens, the marks remain individual and unboxed in a compact in-flow grid. Each page embeds the corresponding local file as a `data:` image so the logo does not depend on a network request. Verified marks are shown without a duplicate visible caption; accessible brand names remain available to screen readers, while brands without a verified standalone logo stay readable as text.

## Assets in use

| Brand | File | Source / note |
| --- | --- | --- |
| Maison Margiela | `maison-margiela.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Maison_Margiela_logo.svg); source listed as maisonmargiela.com. |
| Rick Owens | `rick-owens.svg` | Existing verified local asset; unchanged. |
| Balenciaga | `balenciaga.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Balenciaga_Logo.svg); source is a Dover Street Market PDF. |
| Dolce & Gabbana | `dolce-gabbana.svg` | Existing verified local white wordmark; unchanged. |
| Jean Paul Gaultier | `jean-paul-gaultier.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Jean_Paul_Gaultier_logo.svg); stacked wordmark. |
| Supreme | `supreme.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Supreme_Logo.svg); the red box mark is kept in its original colors. |
| adidas | `adidas-2022.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Adidas_2022_logo.svg); this file is the three-stripe symbol only, not the wordmark. |
| Chrome Hearts | `chrome-hearts.svg` | Wordmark asset referenced by the [official Chrome Hearts site stylesheet](https://www.chromehearts.com/on/demandware.static/Sites-ChromeHearts-Site/-/en_US/v1797176160418/css/global.css). |
| Dior | `dior-2022.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Dior_Logo_2022.svg); source listed as Dior.com. Used for the catalog brand “Dior” only. |
| Shine Luxury Studios | `shine-luxury-studios.png` | Header mark from the brand's [shinelux.eu site](https://shinelux.eu/); the artwork uses the shorter “SHINE LUX” wordmark. |
| Undercover | `undercover.svg` | Existing verified local asset; unchanged. |
| Acne Studios | `acne-studios.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Acne_Studios_Logo.svg); source listed as an Acne Studios CDN asset. |
| Comme des Garçons | `comme-des-garcons.svg` | [Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Comme_des_Garcons_logo.svg); source listed as comme-des-garcons.com. Used for the general brand only. |

The Commons pages describe these text-based marks as public domain for copyright purposes; they also warn that trademarks and other restrictions may still apply. Brand names and marks remain the property of their respective owners.

## Text-only fallbacks

No separately verified, standalone mark is included for **Dior Homme**, **If Six Was Nine**, or **Comme des Garçons Homme**. Those entries retain their full catalog names as text rather than substituting a related brand's mark or cropping a logo from a product photograph.

- Dior's official [Dior Homme Intense page](https://www.dior.com/en_us/beauty/products/dior-homme-intense-Y0479201.html) confirms a DIOR HOMME logo on the bottle cap, but offers product imagery rather than a standalone asset. The shared DIOR wordmark above is therefore not assigned to Dior Homme.
- The [CIRCUS by MANIAC If Six Was Nine page](https://circusbymaniac.shop/pages/ifsixwasnine) confirms the official store, but no isolated logo file was found there. A similarly named third-party site was not treated as an authoritative source.
- The separate Comme des Garçons Homme lettering found in a garment photograph is not an isolated, verified logo file. The general Comme des Garçons wordmark is not assigned to the Homme sub-label.

## Rendering

Monochrome dark marks are displayed in white directly on the page, with no badge, border, or background. The Supreme box remains colored; Dolce & Gabbana's supplied white mark remains white. Verified marks appear without duplicate captions; the three unverified standalone marks retain readable text fallbacks. The logo map, page-anchored positions, edge-fly-in animation, responsive layout, and fallback behavior are covered by `catalog/test_engines.cjs` for both `index.html` and `site/index.html`.
