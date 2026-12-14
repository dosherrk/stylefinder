package com.stylesense.app;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local translations for the native interface. Product names remain as provided by the catalog. */
final class LocaleText {
    private static final Map<String, String> EN = new HashMap<>();

    static {
        add("Фото", "Photo");
        add("Выбери фото", "Choose a photo");
        add("Образ", "Outfit");
        add("Каталог", "Catalog");
        add("Профиль", "Profile");
        add("Настройки", "Settings");
        add("Фильтры", "Filters");
        add("Фильтры ·", "Filters ·");
        add("Поиск по названию или бренду", "Search by name or brand");
        add("Категория", "Category");
        add("Стиль", "Style");
        add("Сезон", "Season");
        add("Кому", "For whom");
        add("Сбросить", "Reset");
        add("Показать", "Show");
        add("Все категории", "All categories");
        add("Все стили", "All styles");
        add("Любой", "Any");
        add("Лето", "Summer");
        add("Зима", "Winter");
        add("Демисезон", "Mid-season");
        add("Женский", "Women's");
        add("Мужской", "Men's");
        add("Не указывать", "Don't specify");
        add("Круглый год", "All year");
        add("Найди свой стиль по фото", "Find your style from a photo");
        add("Загрузи фото в полный рост — нейросеть прочитает силуэт, палитру и детали образа.",
                "Upload a full-length photo — AI will read the silhouette, palette, and outfit details.");
        add("Кому подобрать анализ", "Analyze for");
        add("Каталог и фото вещей находятся в приложении. Фото отправляется через Supabase выбранному AI для анализа и повторно только при запуске AI-подбора вместе со списком допустимых карточек; StyleSense фото не сохраняет.",
                "The catalog and item photos are stored in the app. Your photo is sent through Supabase to the selected AI for analysis and sent again only when you start AI outfit selection with the eligible-card list; StyleSense does not store it.");
        add("Фото отправляется напрямую выбранному AI-провайдеру для анализа и повторно только при запуске AI-подбора вместе со списком допустимых карточек; API-ключ не проходит через StyleSense или Supabase.",
                "Your photo is sent directly to the selected AI provider for analysis and sent again only when you start AI outfit selection with the eligible-card list; the API key never passes through StyleSense or Supabase.");
        add("Подготавливаем фото…", "Preparing photo…");
        add("Выбери фото образа", "Choose an outfit photo");
        add("JPG, PNG или WebP · анализ прямо в приложении", "JPG, PNG, or WebP · analysis runs in the app");
        add("Выбрать фото", "Choose photo");
        add("Фото готово к анализу", "Photo is ready for analysis");
        add("Нейросеть анализирует силуэт, палитру и детали…", "AI is analyzing the silhouette, palette, and details…");
        add("Другое фото", "Different photo");
        add("Анализ…", "Analyzing…");
        add("Анализировать  →", "Analyze  →");
        add("Анализировать →", "Analyze →");
        add("ТВОЙ СТИЛЬ", "YOUR STYLE");
        add("Стиль определён", "Style identified");
        add("Близкие стили", "Similar styles");
        add("Что заметила нейросеть", "What the AI noticed");
        add("Идеи для образа", "Outfit ideas");
        add("AI-анализ", "AI analysis");
        add("Подобрать вещи этого стиля  →", "Find pieces in this style  →");
        add("Палитра образа", "Outfit palette");
        add("Собери образ", "Build an outfit");
        add("Собрать образ  →", "Build outfit  →");
        add("Собрать образ →", "Build outfit →");
        add("Найди свой стиль по фото", "Find your style from a photo");
        add("Анализ образа прямо в приложении", "Outfit analysis, right in the app");
        add("Результат анализа", "Analysis result");
        add("Нейросеть изучает палитру и детали…", "AI is studying the palette and details…");
        add("JPG, PNG или WebP · можно выбрать другое фото", "JPG, PNG, or WebP · you can choose another photo");
        add("Нажми ниже, чтобы открыть подробный разбор", "Tap below to open the full analysis");
        add("Подробный результат  →", "Full results  →");
        add("Изменить", "Change");
        add("Анализируем…", "Analyzing…");
        add("Определить стиль  →", "Identify style  →");
        add("Определить стиль →", "Identify style →");
        add("Твой образ", "Your outfit");
        add("Пересобрать", "Regenerate");
        add("↻  Пересобрать", "↻  Regenerate");
        add("Нажми «Собрать образ», чтобы AI выбрал вещи из допустимого каталога.",
                "Tap Build outfit to let AI choose from eligible catalogue items.");
        add("Для AI-подбора сначала загрузи фото и выполни анализ стиля.",
                "Upload a photo and analyze your style before using AI outfit selection.");
        add("Для AI-подбора сначала выполни анализ стиля.",
                "Analyze your style before using AI outfit selection.");
        add("Анализ фото ещё выполняется. Дождись результата или выбери локальный алгоритм.",
                "Photo analysis is still running. Wait for the result or choose the local algorithm.");
        add("Фото или анализ изменились. Выполни анализ стиля перед AI-подбором.",
                "The photo or analysis changed. Run style analysis before AI outfit selection.");
        add("Анализ обновлён. Нажми «Собрать образ», чтобы запустить AI-подбор.",
                "Analysis updated. Tap Build outfit to start AI selection.");
        add("AI сейчас подбирает комплект из разрешённых карточек каталога.",
                "AI is selecting an outfit from eligible catalogue cards.");
        add("Нейросеть не смогла подобрать допустимый комплект.",
                "AI could not select a valid outfit.");
        add("Попробуй ещё раз.", "Please try again.");
        add("Сначала выбери фото для AI-подбора.", "Choose a photo before starting AI outfit selection.");
        add("Сначала выполни анализ стиля. Можно использовать локальный алгоритм.",
                "Run style analysis first. You can choose the local algorithm.");
        add("Слишком много допустимых карточек для AI-подбора.",
                "There are too many eligible cards for AI outfit selection.");
        add("Выбранный AI-провайдер не поддерживает подбор.",
                "The selected AI provider does not support outfit selection.");
        add("Нейросеть вернула некорректный JSON для комплекта.",
                "AI returned invalid outfit-selection JSON.");
        add("AI вернул пустой ответ при подборе.", "AI returned an empty outfit-selection response.");
        add("Не удалось подключиться к AI-провайдеру. Проверь интернет и попробуй ещё раз.",
                "Couldn't connect to the AI provider. Check your connection and try again.");
        add("В исходном архиве выбранного стиля недостаточно подходящих вещей для комплекта.",
                "There are not enough eligible items in the selected style's source archive.");
        add("Локальный алгоритм не нашёл полный комплект в исходном архиве.",
                "The local algorithm could not find a complete outfit in the source archive.");
        add("Локальный алгоритм запущен по твоему выбору; AI-подбор не использовался.",
                "The local algorithm ran at your request; AI selection was not used.");
        add("AI выбрал комплект только из разрешённых карточек исходного архива.",
                "AI selected an outfit only from eligible source-archive cards.");
        add("AI использовал только карточки исходного архива выбранного стиля. Фото и анализ отправлены тому же провайдеру вместе со списком допустимых карточек.",
                "AI used only cards from the selected style's source archive. The photo and analysis were sent to the same provider with the eligible-card list.");
        add("Результат выбран локальным алгоритмом по твоему явному запросу; AI не использовался.",
                "This outfit was selected by the local algorithm at your explicit request; AI was not used.");
        add("Использовать локальный алгоритм", "Use local algorithm");
        add("Повторить AI-подбор", "Retry AI selection");
        add("Модель: ", "Model: ");
        add("Не удалось собрать образ под эти параметры. Попробуй другой стиль, сезон или пол.",
                "Couldn't build an outfit with these settings. Try a different style, season, or gender.");
        add("НАЙТИ ПО НАЗВАНИЮ", "SEARCH BY NAME");
        add("Закрыть", "Close");
        add("Авито", "Avito");
        add("Верх", "Top");
        add("Низ", "Bottom");
        add("Платье", "Dress");
        add("Обувь", "Shoes");
        add("Верхняя одежда", "Outerwear");
        add("Аксессуары", "Accessories");
        add("Головной убор", "Headwear");
        add("Купальник", "Swimwear");
        add("Вещь", "Item");
        add("Подготовка загрузки…", "Preparing download…");
        add("код", "code");
        add("STYLE SENSE  ·  ОБНОВЛЕНИЕ", "STYLE SENSE  ·  UPDATE");
        add("Новая версия готова", "A new version is ready");
        add("Скачать обновление StyleSense? Установка начнётся после загрузки файла.",
                "Download the StyleSense update? Installation will start after the file downloads.");
        add("Скачать обновление", "Download update");
        add("Позже", "Later");
        add("Не предлагать эту версию", "Don't offer this version");
        add("ЗАГРУЗКА", "DOWNLOADING");
        add("Сервис загрузки недоступен. Попробуй ещё раз.", "The download service is unavailable. Try again.");
        add("StyleSense · обновление", "StyleSense · update");
        add("Скачивание APK-файла", "Downloading APK file");
        add("Не удалось начать загрузку. Проверь интернет и повтори.", "Couldn't start the download. Check your connection and try again.");
        add("Свернуть окно", "Minimize");
        add("Загрузка занимает слишком долго. Проверь соединение и повтори.", "The download is taking too long. Check your connection and try again.");
        add("Файл скачан, но его не удалось открыть. Попробуй ещё раз.", "The file downloaded, but couldn't be opened. Try again.");
        add("Загрузка завершена · открываем установку…", "Download complete · opening installer…");
        add("Загрузка не удалась. Проверь соединение и попробуй ещё раз.", "Download failed. Check your connection and try again.");
        add("Загружено", "Downloaded");
        add("из", "of");
        add("Скачиваем файл обновления…", "Downloading update file…");
        add("КБ", "KB");
        add("МБ", "MB");
        add("Попробовать ещё раз", "Try again");
        add("Не удалось открыть установщик Android.", "Couldn't open the Android installer.");
        add("ПОСЛЕДНИЙ ШАГ", "ONE LAST STEP");
        add("Разрешить установку", "Allow installation");
        add("Android попросит разрешить установку обновлений StyleSense из этого приложения.",
                "Android will ask you to allow StyleSense updates to be installed from this app.");
        add("Открыть настройки", "Open settings");
        add("Не сейчас", "Not now");
        add("ОБНОВЛЕНИЕ", "UPDATE");
        add("ОШИБКА ЗАГРУЗКИ", "DOWNLOAD ERROR");
        add("Любимые аутфиты", "Favorite outfits");
        add("Любимые вещи", "Favorite items");
        add("ПОСЛЕДНИЙ УСПЕШНЫЙ АНАЛИЗ", "LATEST SUCCESSFUL ANALYSIS");
        add("Последний успешный анализ", "Latest successful analysis");
        add("После успешного анализа здесь появится твой стиль.", "Your style will appear here after a successful analysis.");
        add("Посмотреть результат  →", "View results  →");
        add("Определи стиль по фото  →", "Find your style from a photo  →");
        add("В гостевом режиме данные пока хранятся на устройстве. Войдите, чтобы синхронизировать их.", "As a guest, your data is stored on this device. Sign in to sync it.");
        add("Синхронизируем профиль, избранное и настройки образа…", "Syncing your profile, favorites, and outfit preferences…");
        add("Личные данные синхронизированы с облаком.", "Personal data is synced with the cloud.");
        add("Серверная база данных ещё не подготовлена. Данные сохранены на устройстве.", "The server database isn't ready yet. Your data is saved on this device.");
        add("Нет связи с облаком. Изменения сохранены на устройстве и будут отправлены позже.", "Couldn't reach the cloud. Changes are saved on this device and will be sent later.");
        add("Данные хранятся на устройстве до входа в аккаунт.", "Data stays on this device until you sign in.");
        add("Войдите или создайте аккаунт, чтобы синхронизировать данные и пользоваться примеркой.", "Sign in or create an account to sync your data and use try-on.");
        add("Сохранённых образов пока нет", "No favorite outfits yet");
        add("Сохранённых вещей пока нет", "No favorite items yet");
        add("Сохранить образ", "Save outfit");
        add("Удалить образ из избранного", "Remove outfit from favorites");
        add("Удалить вещь из избранного", "Remove item from favorites");
        add("В избранном", "Saved to favorites");
        add("Настройки", "Settings");
        add("Светлая тема", "Light theme");
        add("Светлая палитра интерфейса", "Use a light color palette for the app");
        add("Автоматически проверять обновления", "Check for updates automatically");
        add("При включении приложение проверяет новые версии при запуске.", "When enabled, the app checks for new versions at startup.");
        add("Язык интерфейса", "App language");
        add("Русский", "Russian");
        add("English", "English");
        add("Версия приложения", "App version");
        add("Нажми, чтобы проверить обновления", "Tap to check for updates");
        add("AI-ПРОВАЙДЕР", "AI PROVIDER");
        add("Выбери, чем анализировать фото", "Choose how to analyze photos");
        add("По умолчанию используется встроенный анализ StyleSense.", "Built-in StyleSense analysis is selected by default.");
        add("StyleSense · встроенный", "StyleSense · built in");
        add("Совместимый API", "Compatible API");
        add("Запрос идёт через встроенный анализ StyleSense. Личный API-ключ не нужен.", "Requests use the built-in StyleSense analysis. No personal API key is needed.");
        add("Фото отправляется напрямую выбранному API. API-ключ шифруется Android Keystore и не передаётся через Supabase.", "The photo is sent directly to the selected API. The key is encrypted with Android Keystore and is never sent through Supabase.");
        add("Адрес API (HTTPS)", "API address (HTTPS)");
        add("Например, https://example.com/v1", "For example, https://example.com/v1");
        add("Модель", "Model");
        add("ID модели с поддержкой изображений", "Image-capable model ID");
        add("API-ключ", "API key");
        add("Вставь ключ; пустое поле оставит текущий", "Paste a key; leave blank to keep the current one");
        add("Ключ сохранён. Введи новый, чтобы заменить его.", "A key is saved. Enter a new one to replace it.");
        add("Новый ключ будет зашифрован и сохранён на устройстве.", "The new key will be encrypted and saved on this device.");
        add("Сохранённый ключ будет удалён при нажатии «Сохранить».", "The saved key will be deleted when you tap Save.");
        add("Ключ сохранён локально в зашифрованном виде.", "The key is stored locally in encrypted form.");
        add("Ключ ещё не добавлен. Без него анализ не запустится.", "No key has been added. Analysis won't run without one.");
        add("Удалить сохранённый ключ", "Delete saved key");
        add("Ключ Gemini создаётся в Google AI Studio.", "Create a Gemini key in Google AI Studio.");
        add("Нужен API-ключ OpenAI с доступом к выбранной модели.", "An OpenAI API key with access to the selected model is required.");
        add("Нужен API-ключ Anthropic с доступом к выбранной модели.", "An Anthropic API key with access to the selected model is required.");
        add("Укажи HTTPS base URL и модель OpenAI Chat Completions-совместимого API.", "Enter the HTTPS base URL and model for an OpenAI Chat Completions-compatible API.");
        add("Сохранить настройки AI", "Save AI settings");
        add("Настройки AI сохранены.", "AI settings saved.");
        add("Не удалось сохранить настройки AI.", "Couldn't save AI settings.");
        add("Проверь формат HTTPS-адреса API.", "Check the HTTPS API address format.");
        add("Нужен HTTPS-адрес без логина, пароля и параметров URL.", "Use an HTTPS address without a username, password, or URL parameters.");
        add("Укажи адрес API.", "Enter an API address.");
        add("Адрес API слишком длинный.", "The API address is too long.");
        add("Укажи ID модели OpenAI-совместимого API.", "Enter the model ID for the OpenAI-compatible API.");
        add("Сохранённый API-ключ повреждён. Добавь его ещё раз.", "The saved API key is damaged. Add it again.");
        add("Сохранённый API-ключ недоступен. Добавь его ещё раз.", "The saved API key is unavailable. Add it again.");
        add("Не удалось зашифровать API-ключ в Android Keystore.", "Couldn't encrypt the API key with Android Keystore.");
        add("Добавь API-ключ выбранного провайдера в настройках.", "Add the selected provider's API key in Settings.");
        add("Укажи модель для выбранного AI-провайдера в настройках.", "Choose a model for the selected AI provider in Settings.");
        add("Провайдер отклонил запрос. Проверь модель и поддержку анализа изображений.", "The provider rejected the request. Check the model and image-analysis support.");
        add("API-ключ отклонён или у него нет доступа к этой модели.", "The API key was rejected or doesn't have access to this model.");
        add("Модель или endpoint не найдены. Проверь параметры AI-провайдера.", "The model or endpoint wasn't found. Check the AI provider settings.");
        add("Лимит запросов API исчерпан или слишком много запросов. Проверь тариф и попробуй позже.", "The API limit was reached or there were too many requests. Check your plan and try again later.");
        add("Провайдер вернул пустой ответ.", "The provider returned an empty response.");
        add("AI-провайдер вернул некорректный ответ.", "The AI provider returned an invalid response.");
        add("AI вернул некорректный JSON. Попробуй ещё раз.", "The AI returned invalid JSON. Try again.");
        add("Не удалось разобрать структурированный ответ AI.", "Couldn't parse the structured AI response.");
        add("AI не смог определить стиль по этому фото.", "The AI couldn't identify a style in this photo.");
        add("Нейросеть вернула стиль, которого нет в каталоге. Повтори анализ.", "The AI returned a style that is not in the catalog. Run the analysis again.");
        add("Проверить обновления", "Check for updates");
        add("Проверяем обновления…", "Checking for updates…");
        add("Установлена последняя версия StyleSense.", "You have the latest version of StyleSense.");
        add("Не удалось проверить обновления. Проверь интернет и попробуй ещё раз.", "Couldn't check for updates. Check your connection and try again.");
        add("Проверка обновлений уже выполняется.", "An update check is already in progress.");
        add("N", "N");
        add("Удалить из избранного", "Remove from favorites");
        add("Добавить в избранное", "Add to favorites");
        add("В избранном", "Saved to favorites");
        add("Найдено", "Found");
        add("по запросу", "for query");
        add("Показать ещё", "Show more");
        add("поиск", "search");
        add("Стиль определён", "Style identified");
        add("archive fashion", "Archive Fashion");
        add("indie sleaze", "Indie Sleaze");
        add("casual", "Casual");
        add("old money", "Old Money");
        add("vintage", "Vintage");
        add("y2k", "Y2K");
        add("streetwear", "Streetwear");
        add("Не удалось прочитать фото. Попробуй JPG, PNG или WebP.", "Couldn't read the photo. Try JPG, PNG, or WebP.");
        add("Не удалось подключиться к нейросети. Проверь интернет и попробуй ещё раз.", "Couldn't connect to AI. Check your internet connection and try again.");
        add("Дневной лимит анализа исчерпан. Попробуй позже.", "The daily analysis limit has been reached. Try again later.");
        add("Фото слишком большое. Выбери другое изображение.", "The photo is too large. Choose another image.");
        add("Нейросеть временно занята. Подожди немного и повтори.", "AI is temporarily busy. Wait a moment and try again.");
        add("Не удалось получить ответ от нейросети. Проверь интернет и попробуй ещё раз.", "Couldn't get a response from AI. Check your internet connection and try again.");
        add("Фото образа", "Outfit photo");
        add("Не удалось открыть файл.", "Couldn't open the file.");
        add("Файл не похож на изображение.", "The file doesn't appear to be an image.");
        add("Не удалось прочитать фото.", "Couldn't read the photo.");
        add("Нейросеть вернула некорректный ответ.", "AI returned an invalid response.");
        add("Не получилось подготовить фото.", "Couldn't prepare the photo.");
        add("Примерка", "Try-on");
        add("Визуальная примерка", "Virtual try-on");
        add("Примерьте собранный образ на своё фото. Нужны общий аккаунт StyleSense и интернет.", "See your selected outfit on your photo. A shared StyleSense account and internet connection are required.");
        add("Аккаунт для примерки", "Account for try-on");
        add("Войдите в аккаунт, чтобы использовать примерку", "Sign in to use try-on");
        add("Управлять", "Manage");
        add("Подойдут те же email и пароль, что используются на сайте.", "Use the same email and password as on the website.");
        add("Ваше фото", "Your photo");
        add("Выберите фото в полный рост, чтобы подготовить примерку.", "Choose a full-length photo to prepare your try-on.");
        add("Изменить фото", "Change photo");
        add("Исходное фото остаётся в памяти приложения; при запуске оно передавалось бы через Supabase в GenAPI.", "The source photo stays in app memory; if started, it would be sent through Supabase to GenAPI.");
        add("Вещи из текущего образа", "Pieces from the current outfit");
        add("Сначала соберите комплект во вкладке «Образ».", "Build an outfit first in the Outfit tab.");
        add("Выберите вещи, которые хотите добавить в визуализацию.", "Select the pieces to include in the visualization.");
        add("Выбрано:", "Selected:");
        add("из", "of");
        add("Добавить вещь в примерку", "Add piece to try-on");
        add("Сцена для примерки", "Try-on scene");
        add("Сезон сцены", "Scene season");
        add("Не выбран", "Not selected");
        add("Весна", "Spring");
        add("Осень", "Autumn");
        add("Фон", "Background");
        add("Город — Москва-Сити", "City — Moscow City");
        add("Парк", "Park");
        add("Японская школа", "Japanese school");
        add("Сезон меняет атмосферу и освещение; выбранные вещи остаются прежними.", "The season changes the scene atmosphere and lighting; selected pieces stay the same.");
        add("Подтверждаю право использовать фото и понимаю, что исходное фото и выбранные изображения вещей будут переданы Supabase и GenAPI для генерации. Условия хранения GenAPI определяются политикой провайдера.", "I confirm I have the right to use this photo and understand the source photo and selected item images will be sent to Supabase and GenAPI for generation. GenAPI data retention is governed by the provider's policy.");
        add("Примерка пока не активирована", "Try-on is not active yet");
        add("Серверная функция ещё не развёрнута. В этой версии фото не отправляется и платная генерация не запускается.", "The server function is not deployed yet. This version does not send photos or start paid generation.");
        add("Создать примерку", "Generate try-on");
        add("Выполняем примерку…", "Generating try-on…");
        add("Генерация выполняется. Не закрывайте экран…", "Generation is running. Keep this screen open…");
        add("Результат примерки", "Try-on result");
        add("Визуализация иллюстративна: точная посадка и свойства товара не гарантируются. Временная ссылка действует 15 минут.", "This is an illustrative visualization; exact fit and product properties are not guaranteed. The temporary link expires in 15 minutes.");
        add("Открыть или сохранить результат", "Open or save result");
        add("Готово. Откройте или сохраните изображение; временная ссылка живёт 15 минут.", "Done. Open or save the image; the temporary link lasts 15 minutes.");
        add("Примерка пока отключена: фото не отправлено.", "Try-on is currently disabled; no photo was sent.");
        add("Подготавливаем фото и проверяем сессию…", "Preparing photos and checking the session…");
        add("Генерация выполняется", "Generating");
        add("Статус платного запроса неясен. Не запускайте повторно сегодня: сначала проверьте лимит и результат.", "The paid request status is unclear. Do not run it again today; first check the quota and result.");
        add("Набор изображений слишком большой. Уберите несколько вещей; дневная попытка не должна быть использована.", "The image set is too large. Remove a few items; today's attempt should not have been used.");
        add("Не удалось подготовить изображение одной из вещей. Измените комплект и попробуйте снова.", "Couldn't prepare one item image. Change the outfit and try again.");
        add("Серверная часть ещё не настроена для Android.", "The server is not configured for Android yet.");
        add("Проверка безопасности", "Security check");
        add("Пройдите проверку, чтобы подготовить запуск примерки.", "Complete the check to prepare the try-on.");
        add("Загружаем проверку…", "Loading verification…");
        add("Проверка истекла. Пройдите её ещё раз.", "Verification expired. Complete it again.");
        add("Не удалось пройти проверку. Попробуйте позже.", "Verification failed. Try again later.");
        add("Проверка временно недоступна.", "Verification is temporarily unavailable.");
        add("Проверка не загрузилась.", "Verification did not load.");
        add("Аккаунт StyleSense", "StyleSense account");
        add("Общий аккаунт StyleSense", "Shared StyleSense account");
        add("Используйте те же email и пароль, что и на сайте. Для нового аккаунта потребуется подтвердить email.", "Use the same email and password as on the website. New accounts must confirm their email.");
        add("Регистрация", "Create account");
        add("Войти", "Sign in");
        add("Пароль · не менее 8 символов", "Password · at least 8 characters");
        add("Забыли пароль?", "Forgot password?");
        add("Отправить ссылку", "Send link");
        add("Создать аккаунт", "Create account");
        add("Если адрес новый, письмо с подтверждением отправлено. Подтвердите email, затем войдите в приложение.", "If this is a new address, a confirmation email has been sent. Confirm it, then sign in to the app.");
        add("Если аккаунт с этим адресом существует, письмо со ссылкой уже отправлено.", "If an account exists for this address, a reset link has been sent.");
        add("Связываемся с аккаунтом…", "Connecting to your account…");
        add("Сначала подтвердите email по ссылке из письма.", "Confirm your email using the link we sent first.");
        add("Аккаунт с таким email уже существует. Войдите или восстановите пароль.", "An account with this email already exists. Sign in or reset your password.");
        add("Пароль должен содержать не менее 8 символов.", "Password must contain at least 8 characters.");
        add("Слишком много попыток. Подождите и попробуйте снова.", "Too many attempts. Wait a while and try again.");
        add("Регистрация и сброс пароля пока не настроены на сервере. Попробуйте позже.", "Sign-up and password reset are not configured on the server yet. Try again later.");
        add("Не удалось безопасно сохранить сессию на этом устройстве.", "Couldn't securely save the session on this device.");
        add("Сессия истекла. Войдите снова.", "Your session expired. Sign in again.");
        add("Не удалось связаться с сервисом входа. Проверьте интернет и попробуйте позже.", "Couldn't reach the sign-in service. Check your connection and try again later.");
        add("Сессия аккаунта хранится на устройстве в зашифрованном виде.", "The account session is encrypted on this device.");
        add("Войдите или создайте аккаунт, чтобы пользоваться примеркой.", "Sign in or create an account to use try-on.");
        add("Войти или зарегистрироваться", "Sign in or create an account");
        add("Примерить этот образ →", "Try on this outfit →");
        add("Управлять аккаунтом", "Manage account");
        add("Выйти", "Sign out");
        add("Введите корректный email.", "Enter a valid email.");
        add("Пароль должен содержать от 8 до 128 символов.", "Password must be 8 to 128 characters.");
        add("Отправляем ссылку…", "Sending link…");
        add("Выходим из аккаунта…", "Signing out…");
        add("Выполняем запрос…", "Submitting…");
        add("Не удалось завершить примерку.", "Couldn't complete the try-on.");
        add("Не удалось завершить примерку. Проверьте подключение и попробуйте позже.", "Couldn't complete the try-on. Check your connection and try again later.");
        add("Не удалось подготовить результат. Если запрос уже отправлен, не повторяйте запуск сегодня.", "Couldn't prepare the result. If the request was sent, don't start it again today.");
        add("Не удалось связаться с сервисом входа. Проверьте подключение и попробуйте снова.", "Couldn't reach the sign-in service. Check your connection and try again.");
        add("Добавить вещь в примерку", "Add piece to try-on");
    }

    private LocaleText() {}

    private static void add(String ru, String en) {
        EN.put(ru.toLowerCase(Locale.ROOT), en);
    }

    static String translate(String source, boolean english) {
        if (source == null || source.isEmpty() || !english) return source;
        String original = source;
        String trimmed = source.trim();
        String key = trimmed.toLowerCase(Locale.ROOT);
        String exact = EN.get(key);
        if (exact != null) {
            if (isAllUpper(original)) return exact.toUpperCase(Locale.ROOT);
            return exact;
        }

        Matcher m = Pattern.compile("^(\\d+)\\s+(позиций|позиция|позиции|позицию|вещей|вещи|вещь)(\\s+в каталоге)?(\\s+по запросу)?$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(trimmed);
        if (m.matches()) {
            String result = itemCount(m.group(1));
            if (m.group(3) != null) result += " in catalog";
            if (m.group(4) != null) result += " matching search";
            return result;
        }

        m = Pattern.compile("^фильтры\\s*[·•]\\s*(\\d+)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(trimmed);
        if (m.matches()) return "Filters · " + m.group(1);

        m = Pattern.compile("^найдено\\s+(\\d+)\\s+(?:позиций|позиция|позиции|позицию)(?:\\s*·\\s*«(.+)»)?$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(trimmed);
        if (m.matches()) return "Found " + itemCount(m.group(1))
                + (m.group(2) == null ? "" : " for “" + m.group(2) + "”");

        m = Pattern.compile("^показать\\s+(\\d+)\\s+(?:позиций|позиция|позиции|позицию)$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(trimmed);
        if (m.matches()) return "Show " + itemCount(m.group(1));

        m = Pattern.compile("^(\\d+)\\s+сохранено$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(trimmed);
        if (m.matches()) return m.group(1) + " saved";

        m = Pattern.compile("^(\\d+)\\s+вещей(?:\\s*·\\s*(.+))?$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(trimmed);
        if (m.matches()) return itemCount(m.group(1))
                + (m.group(2) == null ? "" : " · " + m.group(2));

        if (trimmed.startsWith("код ")) return "code " + trimmed.substring(4);
        if (trimmed.startsWith("Показать ещё  ")) return "Show more  " + trimmed.substring("Показать ещё  ".length());

        m = Pattern.compile("^Загружено\\s+(.+?)\\s+из\\s+(.+)$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(trimmed);
        if (m.matches()) return "Downloaded " + englishSize(m.group(1)) + " of " + englishSize(m.group(2));

        String result = source.replace("AI-анализ", "AI analysis");
        m = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*с(?=$|[^\\p{L}])",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(result);
        result = m.replaceAll("$1 s");
        return result;
    }

    private static String englishSize(String value) {
        return value.replace("КБ", "KB").replace("кб", "KB")
                .replace("МБ", "MB").replace("мб", "MB");
    }

    private static String itemCount(String raw) {
        try {
            long count = Long.parseLong(raw);
            return count + (count == 1 ? " item" : " items");
        } catch (Exception ignored) {
            return raw + " items";
        }
    }

    private static boolean isAllUpper(String value) {
        boolean hasLetter = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isLetter(c)) {
                hasLetter = true;
                if (Character.isLowerCase(c)) return false;
            }
        }
        return hasLetter;
    }
}
