import com.stylesense.app.OutfitEngine;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Проверка движка на реальном каталоге: размеры, состав, суммы. */
public class EngineTest {

    /** Разбор строки ["T","Название","Бренд",2200,"ca","u","all","поиск","pid","color",""] */
    static final Pattern ROW = Pattern.compile(
            "\\[\"([^\"]*)\",\"([^\"]*)\",\"([^\"]*)\",(\\d+),\"([^\"]*)\",\"([^\"]*)\",\"([^\"]*)\",\"[^\"]*\",\"([^\"]*)\",\"([^\"]*)\",\"[^\"]*\"\\]");

    static List<OutfitEngine.Item> parse(String json) {
        List<OutfitEngine.Item> out = new ArrayList<>();
        Matcher m = ROW.matcher(json);
        while (m.find()) {
            out.add(new OutfitEngine.Item(
                    m.group(1), m.group(2), m.group(3), Integer.parseInt(m.group(4)),
                    m.group(5), m.group(6), m.group(7), m.group(8), m.group(9)));
        }
        return out;
    }

    public static void main(String[] a) throws Exception {
        String json = new String(Files.readAllBytes(Paths.get(a[0])), StandardCharsets.UTF_8);
        List<OutfitEngine.Item> items = parse(json);
        System.out.println("catalog parsed: " + items.size());
        if (items.size() != 2482) {
            System.out.println("RESULT: FAIL (size)");
            System.exit(1);
        }

        String[][] cases = {
                {"casual", "any", "all", "0"},
                {"smart", "f", "summer", "30000"},
                {"streetwear", "m", "winter", "0"},
                {"oldmoney", "any", "all", "150000"},
                {"goth", "f", "winter", "60000"},
                {"coquette", "f", "summer", "15000"},
                {"classic", "m", "all", "0"},
                {"y2k", "f", "all", "30000"},
                {"boho", "f", "summer", "0"},
                {"avantgarde", "any", "all", "200000"},
        };

        int ok = 0;
        for (String[] c : cases) {
            int budget = Integer.parseInt(c[3]);
            OutfitEngine.Outfit o = OutfitEngine.build(c[0], c[1], c[2], budget, items);
            StringBuilder ids = new StringBuilder();
            for (OutfitEngine.Item it : o.items) ids.append(it.cat);
            boolean within = budget == 0 || o.total() <= budget;
            boolean nonEmpty = o.items.size() >= 3;
            if (within && nonEmpty) ok++;
            System.out.println(String.format("%-12s %-4s %-7s %7d -> %d items, %8d RUB %s [%s]",
                    c[0], c[1], c[2], budget, o.items.size(), o.total(),
                    (within && nonEmpty) ? "ok" : "BAD", ids));
        }
        System.out.println("RESULT: " + ok + "/" + cases.length + " наборов собраны корректно");
        if (ok < cases.length) System.exit(1);
    }
}
