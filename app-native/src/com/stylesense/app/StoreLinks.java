package com.stylesense.app;

import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/** Поисковые ссылки магазинов — это поиск по названию, не цена или наличие товара. */
final class StoreLinks {

    static final class Link {
        final String name;
        final String shortName;
        final String baseUrl;

        Link(String name, String shortName, String baseUrl) {
            this.name = name;
            this.shortName = shortName;
            this.baseUrl = baseUrl;
        }

        String url(OutfitEngine.Item item) {
            String query = item.search == null || item.search.trim().isEmpty()
                    ? item.brand + " " + item.name : item.search;
            return baseUrl + Uri.encode(query);
        }
    }

    private StoreLinks() {}

    static List<Link> forItem(OutfitEngine.Item item) {
        List<Link> out = new ArrayList<>();
        out.add(new Link("Авито", "Авито", "https://www.avito.ru/rossiya?q="));
        out.add(new Link("Lamoda", "Lamoda", "https://www.lamoda.ru/catalogsearch/result/?q="));
        out.add(new Link("Wildberries", "WB", "https://www.wildberries.ru/catalog/0/search.aspx?search="));
        out.add(new Link("Ozon", "Ozon", "https://www.ozon.ru/search/?text="));
        if (item.price >= 10000) {
            out.add(new Link("ASOS", "ASOS", "https://www.asos.com/search/?q="));
            out.add(new Link("Zalando", "Zalando", "https://www.zalando.ru/catalog/?q="));
        }
        if (item.price >= 30000) {
            out.add(new Link("Poizon", "Poizon", "https://poizon.ru/search?keyword="));
            out.add(new Link("Farfetch", "Farfetch", "https://www.farfetch.com/ru/shopping/items/search/items.aspx?q="));
            out.add(new Link("SSENSE", "SSENSE", "https://www.ssense.com/en-us/search?q="));
        }
        return out;
    }
}
