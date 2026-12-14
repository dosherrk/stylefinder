package com.stylesense.app;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Account-scoped personal-data sync. Guest data stays local until the first successful account sync. */
final class UserDataSync {
    private static final int STATUS_LOCAL = 0;
    private static final int STATUS_SYNCING = 1;
    private static final int STATUS_SYNCED = 2;
    private static final int STATUS_ERROR = 3;
    private static final int CONNECT_TIMEOUT_MS = 12000;
    private static final int READ_TIMEOUT_MS = 20000;
    private static final int MAX_RESPONSE_BYTES = 4 * 1024 * 1024;
    private static final int MAX_ITEMS = 2000;
    private static final int MAX_OUTFITS = 500;
    private static final String TABLE = "app_user_data";

    private final MainActivity activity;
    private final SupabaseAuth auth;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable debouncedUpload = this::enqueueCurrentSync;

    private volatile String activeUserId = "";
    private volatile long generation;
    private volatile boolean initialComplete;
    private volatile boolean initialQueued;
    private volatile long initialQueuedGeneration = -1;
    private volatile int status = STATUS_LOCAL;
    private volatile boolean missingTable;
    private volatile long lastCloudCheckAt;
    private volatile boolean closed;

    UserDataSync(MainActivity activity, SupabaseAuth auth) {
        this.activity = activity;
        this.auth = auth;
    }

    synchronized void onAuthStateChanged() {
        if (closed) return;
        String userId = auth == null || !auth.isSignedIn() ? "" : auth.userId();
        if (userId.isEmpty()) {
            activeUserId = "";
            generation++;
            initialComplete = false;
            initialQueued = false;
            initialQueuedGeneration = -1;
            main.removeCallbacks(debouncedUpload);
            setStatus(STATUS_LOCAL, false);
            return;
        }
        if (!userId.equals(activeUserId)) {
            activeUserId = userId;
            generation++;
            initialComplete = false;
            initialQueued = false;
            initialQueuedGeneration = -1;
            lastCloudCheckAt = 0;
        }
        if (!initialComplete) queueInitial(userId, generation);
    }

    void onAppResumed() {
        if (closed || auth == null || !auth.isSignedIn()) return;
        String userId = auth.userId();
        if (userId.isEmpty()) return;
        synchronized (this) {
            if (!userId.equals(activeUserId)) {
                onAuthStateChanged();
                return;
            }
            if (!initialComplete) {
                queueInitial(userId, generation);
                return;
            }
            if (LocalData.isDirtyForUser(activity, userId)) {
                requestSync();
                return;
            }
            long now = System.currentTimeMillis();
            if (now - lastCloudCheckAt < 30000L) return;
            lastCloudCheckAt = now;
            final long taskGeneration = generation;
            worker.execute(() -> refreshFromCloud(userId, taskGeneration));
        }
    }

    void requestSync() {
        if (closed || auth == null || !auth.isSignedIn()) return;
        String userId = auth.userId();
        if (userId.isEmpty()) return;
        synchronized (this) {
            if (!userId.equals(activeUserId)) {
                onAuthStateChanged();
                return;
            }
            if (!initialComplete) {
                queueInitial(userId, generation);
                return;
            }
            main.removeCallbacks(debouncedUpload);
            main.postDelayed(debouncedUpload, 450L);
        }
    }

    String statusMessage() {
        if (auth == null || !auth.isSignedIn()) {
            return activity.t("В гостевом режиме данные пока хранятся на устройстве. Войдите, чтобы синхронизировать их.");
        }
        if (status == STATUS_SYNCING) return activity.t("Синхронизируем профиль, избранное и настройки образа…");
        if (status == STATUS_SYNCED) return activity.t("Личные данные синхронизированы с облаком.");
        if (status == STATUS_ERROR && missingTable) {
            return activity.t("Серверная база данных ещё не подготовлена. Данные сохранены на устройстве.");
        }
        if (status == STATUS_ERROR) {
            return activity.t("Нет связи с облаком. Изменения сохранены на устройстве и будут отправлены позже.");
        }
        return activity.t("Данные хранятся на устройстве до входа в аккаунт.");
    }

    private synchronized void queueInitial(String userId, long taskGeneration) {
        if (closed || !userId.equals(activeUserId)) return;
        if (initialQueued && initialQueuedGeneration == taskGeneration) return;
        initialQueued = true;
        initialQueuedGeneration = taskGeneration;
        setStatus(STATUS_SYNCING, false);
        worker.execute(() -> {
            try {
                initialSync(userId, taskGeneration);
            } finally {
                synchronized (UserDataSync.this) {
                    if (initialQueuedGeneration == taskGeneration) {
                        initialQueued = false;
                        initialQueuedGeneration = -1;
                    }
                }
            }
        });
    }

    private void initialSync(String userId, long taskGeneration) {
        final long startingRevision;
        final JSONObject userCacheAtStart;
        final boolean userWasDirty;
        final JSONObject guest;
        final long guestRevision;
        final boolean guestHasData;
        synchronized (LocalData.class) {
            startingRevision = LocalData.revisionForUser(activity, userId);
            userCacheAtStart = LocalData.snapshotForUser(activity, userId);
            userWasDirty = LocalData.isDirtyForUser(activity, userId);
            guest = LocalData.guestSnapshot(activity);
            guestRevision = LocalData.guestRevision(activity);
            guestHasData = LocalData.snapshotHasData(guest);
        }
        try {
            JSONObject remote = fetchRemote(userId);
            if (!isCurrent(userId, taskGeneration)) return;

            JSONObject combined;
            boolean shouldUpload;
            long uploadRevision = -1;
            synchronized (LocalData.class) {
                boolean userDirty = userWasDirty;
                JSONObject userCache = userCacheAtStart;
                if (LocalData.revisionForUser(activity, userId) != startingRevision) {
                    userDirty = true;
                    userCache = LocalData.snapshotForUser(activity, userId);
                }
                combined = userDirty ? sanitizeSnapshot(activity, userCache)
                        : remote == null ? emptySnapshot() : remote;
                if (guestHasData) combined = mergeSnapshots(combined, guest);
                shouldUpload = userDirty || guestHasData
                        || (remote == null && LocalData.snapshotHasData(combined));
                if (shouldUpload) {
                    LocalData.restoreSnapshotForUser(activity, userId, combined, true);
                    uploadRevision = LocalData.revisionForUser(activity, userId);
                } else {
                    LocalData.restoreSnapshotForUser(activity, userId,
                            remote == null ? emptySnapshot() : remote, false);
                }
            }

            if (shouldUpload) {
                if (!isCurrent(userId, taskGeneration)) return;
                upsertRemote(userId, combined);
                LocalData.markCleanForUser(activity, userId, uploadRevision);
                if (guestHasData) LocalData.clearGuestSnapshotIfRevision(activity, guestRevision);
            }
            if (!isCurrent(userId, taskGeneration)) return;
            initialComplete = true;
            lastCloudCheckAt = System.currentTimeMillis();
            setStatus(STATUS_SYNCED, false);
            notifyApplied();
            if (LocalData.isDirtyForUser(activity, userId)) requestSync();
        } catch (SyncException e) {
            if (!isCurrent(userId, taskGeneration)) return;
            if (guestHasData) {
                synchronized (LocalData.class) {
                    JSONObject local = LocalData.snapshotForUser(activity, userId);
                    boolean dirtyNow = userWasDirty
                            || LocalData.revisionForUser(activity, userId) != startingRevision;
                    JSONObject fallback = dirtyNow ? sanitizeSnapshot(activity, local) : emptySnapshot();
                    LocalData.restoreSnapshotForUser(activity, userId,
                            mergeSnapshots(fallback, guest), true);
                }
                notifyApplied();
            }
            initialComplete = false;
            lastCloudCheckAt = 0;
            setStatus(STATUS_ERROR, e.status == 404);
        }
    }

    private void enqueueCurrentSync() {
        if (closed || auth == null || !auth.isSignedIn()) return;
        final String userId = auth.userId();
        if (userId.isEmpty()) return;
        final long taskGeneration = generation;
        worker.execute(() -> {
            if (!isCurrent(userId, taskGeneration)) return;
            if (!initialComplete) {
                queueInitial(userId, taskGeneration);
                return;
            }
            syncDirtySnapshot(userId, taskGeneration);
        });
    }

    private void syncDirtySnapshot(String userId, long taskGeneration) {
        if (!isCurrent(userId, taskGeneration)) return;
        if (!LocalData.isDirtyForUser(activity, userId)) {
            setStatus(STATUS_SYNCED, false);
            return;
        }
        long revision = LocalData.revisionForUser(activity, userId);
        JSONObject snapshot = sanitizeSnapshot(activity,
                LocalData.snapshotForUser(activity, userId));
        setStatus(STATUS_SYNCING, false);
        try {
            upsertRemote(userId, snapshot);
            LocalData.markCleanForUser(activity, userId, revision);
            if (!isCurrent(userId, taskGeneration)) return;
            lastCloudCheckAt = System.currentTimeMillis();
            if (LocalData.isDirtyForUser(activity, userId)) {
                requestSync();
            } else {
                setStatus(STATUS_SYNCED, false);
                notifyApplied();
            }
        } catch (SyncException e) {
            if (isCurrent(userId, taskGeneration)) setStatus(STATUS_ERROR, e.status == 404);
        }
    }

    private void refreshFromCloud(String userId, long taskGeneration) {
        if (!isCurrent(userId, taskGeneration)) return;
        try {
            JSONObject remote = fetchRemote(userId);
            if (!isCurrent(userId, taskGeneration)) return;
            if (LocalData.isDirtyForUser(activity, userId)) {
                syncDirtySnapshot(userId, taskGeneration);
                return;
            }
            if (remote != null) {
                LocalData.restoreSnapshotForUser(activity, userId, remote, false);
                notifyApplied();
            }
            setStatus(STATUS_SYNCED, false);
        } catch (SyncException e) {
            if (isCurrent(userId, taskGeneration)) setStatus(STATUS_ERROR, e.status == 404);
        }
    }

    private boolean isCurrent(String userId, long taskGeneration) {
        return !closed && userId != null && userId.equals(activeUserId)
                && taskGeneration == generation && auth != null && auth.isSignedIn()
                && userId.equals(auth.userId());
    }

    private void setStatus(int next, boolean tableMissing) {
        status = next;
        missingTable = tableMissing;
        main.post(() -> {
            if (!closed && !activity.isFinishing()) activity.onUserDataSyncStateChanged();
        });
    }

    private void notifyApplied() {
        main.post(() -> {
            if (!closed && !activity.isFinishing()) activity.onUserDataSyncApplied();
        });
    }

    void shutdown() {
        synchronized (this) {
            closed = true;
            generation++;
            main.removeCallbacks(debouncedUpload);
        }
        worker.shutdownNow();
    }

    private JSONObject fetchRemote(String userId) throws SyncException {
        String path = "/rest/v1/" + TABLE + "?select=data&user_id=eq." + encode(userId) + "&limit=1";
        String response = request("GET", path, null, "application/json");
        try {
            JSONArray rows = new JSONArray(response);
            if (rows.length() == 0) return null;
            JSONObject row = rows.optJSONObject(0);
            JSONObject data = row == null ? null : row.optJSONObject("data");
            return sanitizeSnapshot(activity, data == null ? emptySnapshot() : data);
        } catch (Exception e) {
            throw new SyncException(0, "invalid_response");
        }
    }

    private void upsertRemote(String userId, JSONObject snapshot) throws SyncException {
        JSONObject payload = new JSONObject();
        try {
            payload.put("user_id", userId);
            payload.put("data", sanitizeSnapshot(activity, snapshot));
            payload.put("updated_at", utcTimestamp(System.currentTimeMillis()));
        } catch (Exception e) {
            throw new SyncException(0, "invalid_payload");
        }
        String path = "/rest/v1/" + TABLE + "?on_conflict=user_id";
        request("POST", path, payload.toString(), "resolution=merge-duplicates,return=minimal");
    }

    private String request(String method, String path, String body, String prefer) throws SyncException {
        HttpURLConnection connection = null;
        try {
            String token = auth.accessToken();
            connection = (HttpURLConnection) new URL(SupabaseConfig.URL + path).openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setUseCaches(false);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("apikey", SupabaseConfig.PUBLISHABLE_KEY);
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Accept", "application/json");
            if (prefer != null && !prefer.isEmpty()) connection.setRequestProperty("Prefer", prefer);
            if (body != null) {
                byte[] bytes = body.getBytes("UTF-8");
                if (bytes.length > MAX_RESPONSE_BYTES) throw new SyncException(413, "payload_too_large");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = connection.getOutputStream()) { out.write(bytes); }
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 200 && code < 400
                    ? connection.getInputStream() : connection.getErrorStream();
            String text = readLimited(stream);
            if (code < 200 || code >= 300) throw new SyncException(code, "http_error");
            return text;
        } catch (SyncException e) {
            throw e;
        } catch (SupabaseAuth.AuthException e) {
            throw new SyncException(e.status, e.code);
        } catch (Exception e) {
            throw new SyncException(0, "network_error");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String readLimited(InputStream stream) throws Exception {
        if (stream == null) return "";
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0, count;
            while ((count = in.read(buffer)) != -1) {
                total += count;
                if (total > MAX_RESPONSE_BYTES) throw new IllegalStateException("response_too_large");
                out.write(buffer, 0, count);
            }
            return out.toString("UTF-8");
        }
    }

    private static String encode(String value) throws SyncException {
        try { return URLEncoder.encode(value, "UTF-8"); }
        catch (Exception e) { throw new SyncException(0, "invalid_user_id"); }
    }

    private static String utcTimestamp(long timeMillis) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(timeMillis));
    }

    static JSONObject emptySnapshot() {
        JSONObject result = new JSONObject();
        JSONObject preferences = new JSONObject();
        try {
            preferences.put("styleId", "casual");
            preferences.put("season", "all");
            preferences.put("gender", "any");
            preferences.put("updatedAt", 0);
            result.put("schemaVersion", 1);
            result.put("favoriteItems", new JSONArray());
            result.put("favoriteOutfits", new JSONArray());
            result.put("latestAnalysis", JSONObject.NULL);
            result.put("analysisUpdatedAt", 0);
            result.put("stylePreferences", preferences);
            result.put("preferencesUpdatedAt", 0);
            result.put("clientUpdatedAt", 0);
        } catch (Exception ignored) {}
        return result;
    }

    static JSONObject sanitizeSnapshot(MainActivity activity, JSONObject raw) {
        JSONObject result = emptySnapshot();
        if (raw == null) return result;
        JSONArray items = sanitizeItems(raw.optJSONArray("favoriteItems"), MAX_ITEMS);
        JSONArray outfits = sanitizeOutfits(raw.optJSONArray("favoriteOutfits"));
        JSONObject analysis = PhotoAnalyzer.sanitizeStoredAnalysis(activity,
                raw.optJSONObject("latestAnalysis"));
        JSONObject rawPreferences = raw.optJSONObject("stylePreferences");
        JSONObject preferences = sanitizePreferences(rawPreferences);
        long analysisAt = Math.max(0, raw.optLong("analysisUpdatedAt", 0));
        long preferencesAt = Math.max(0, raw.optLong("preferencesUpdatedAt",
                preferences.optLong("updatedAt", 0)));
        try {
            preferences.put("updatedAt", preferencesAt);
            result.put("favoriteItems", items);
            result.put("favoriteOutfits", outfits);
            result.put("latestAnalysis", analysis == null ? JSONObject.NULL : analysis);
            result.put("analysisUpdatedAt", analysisAt);
            result.put("stylePreferences", preferences);
            result.put("preferencesUpdatedAt", preferencesAt);
            result.put("clientUpdatedAt", Math.max(0, raw.optLong("clientUpdatedAt", 0)));
        } catch (Exception ignored) {}
        return result;
    }

    static JSONObject mergeSnapshots(JSONObject baseRaw, JSONObject extraRaw) {
        JSONObject result = new JSONObject();
        try {
            Map<String, Object> merged = mergeSnapshotMaps(toJavaMap(baseRaw), toJavaMap(extraRaw));
            for (Map.Entry<String, Object> entry : merged.entrySet()) {
                result.put(entry.getKey(), toJsonValue(entry.getValue()));
            }
        } catch (Exception ignored) {}
        return result;
    }

    /** Pure merge function, kept independent of Android JSON so it can be unit-tested on the JVM. */
    static Map<String, Object> mergeSnapshotMaps(Map<String, Object> baseRaw,
                                                  Map<String, Object> extraRaw) {
        Map<String, Object> base = baseRaw == null ? new LinkedHashMap<>() : baseRaw;
        Map<String, Object> extra = extraRaw == null ? new LinkedHashMap<>() : extraRaw;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("schemaVersion", 1);
        result.put("favoriteItems", mergeItemMaps(asMapList(base.get("favoriteItems")),
                asMapList(extra.get("favoriteItems"))));
        result.put("favoriteOutfits", mergeOutfitMaps(asMapList(base.get("favoriteOutfits")),
                asMapList(extra.get("favoriteOutfits"))));

        Map<String, Object> baseAnalysis = asMap(base.get("latestAnalysis"));
        Map<String, Object> extraAnalysis = asMap(extra.get("latestAnalysis"));
        long baseAnalysisAt = positiveLong(base.get("analysisUpdatedAt"));
        long extraAnalysisAt = positiveLong(extra.get("analysisUpdatedAt"));
        Map<String, Object> chosenAnalysis = baseAnalysis;
        long chosenAnalysisAt = baseAnalysisAt;
        if (extraAnalysis != null && (baseAnalysis == null || extraAnalysisAt >= baseAnalysisAt)) {
            chosenAnalysis = extraAnalysis;
            chosenAnalysisAt = extraAnalysisAt;
        }
        result.put("latestAnalysis", chosenAnalysis);
        result.put("analysisUpdatedAt", chosenAnalysisAt);

        Map<String, Object> basePreferences = safePreferences(asMap(base.get("stylePreferences")));
        Map<String, Object> extraPreferences = safePreferences(asMap(extra.get("stylePreferences")));
        long basePreferencesAt = positiveLong(base.get("preferencesUpdatedAt"));
        if (basePreferencesAt == 0) basePreferencesAt = positiveLong(basePreferences.get("updatedAt"));
        long extraPreferencesAt = positiveLong(extra.get("preferencesUpdatedAt"));
        if (extraPreferencesAt == 0) extraPreferencesAt = positiveLong(extraPreferences.get("updatedAt"));
        Map<String, Object> chosenPreferences = basePreferences;
        long chosenPreferencesAt = basePreferencesAt;
        if (extraPreferencesAt >= basePreferencesAt && extraPreferencesAt > 0) {
            chosenPreferences = extraPreferences;
            chosenPreferencesAt = extraPreferencesAt;
        }
        chosenPreferences.put("updatedAt", chosenPreferencesAt);
        result.put("stylePreferences", chosenPreferences);
        result.put("preferencesUpdatedAt", chosenPreferencesAt);
        result.put("clientUpdatedAt", Math.max(positiveLong(base.get("clientUpdatedAt")),
                positiveLong(extra.get("clientUpdatedAt"))));
        return result;
    }

    private static List<Map<String, Object>> mergeItemMaps(List<Map<String, Object>> first,
                                                            List<Map<String, Object>> second) {
        LinkedHashMap<String, Map<String, Object>> byId = new LinkedHashMap<>();
        addItemMaps(byId, first);
        addItemMaps(byId, second);
        return new ArrayList<>(byId.values());
    }

    private static void addItemMaps(LinkedHashMap<String, Map<String, Object>> target,
                                    List<Map<String, Object>> source) {
        if (source == null) return;
        for (Map<String, Object> value : source) {
            if (target.size() >= MAX_ITEMS || value == null) break;
            String pid = stringValue(value.get("pid"));
            if (pid.isEmpty() || pid.length() > 96 || target.containsKey(pid)) continue;
            target.put(pid, new LinkedHashMap<>(value));
        }
    }

    private static List<Map<String, Object>> mergeOutfitMaps(List<Map<String, Object>> first,
                                                              List<Map<String, Object>> second) {
        LinkedHashMap<String, Map<String, Object>> bySignature = new LinkedHashMap<>();
        addOutfitMaps(bySignature, first);
        addOutfitMaps(bySignature, second);
        return new ArrayList<>(bySignature.values());
    }

    private static void addOutfitMaps(LinkedHashMap<String, Map<String, Object>> target,
                                      List<Map<String, Object>> source) {
        if (source == null) return;
        for (Map<String, Object> value : source) {
            if (target.size() >= MAX_OUTFITS || value == null) break;
            List<Map<String, Object>> items = asMapList(value.get("items"));
            if (items.isEmpty()) continue;
            String signature = stringValue(value.get("styleId")) + "|" + outfitMapSignature(items);
            if (target.containsKey(signature)) continue;
            Map<String, Object> outfit = new LinkedHashMap<>(value);
            outfit.put("items", new ArrayList<>(items));
            target.put(signature, outfit);
        }
    }

    private static String outfitMapSignature(List<Map<String, Object>> items) {
        List<String> ids = new ArrayList<>();
        for (Map<String, Object> item : items) {
            if (item != null) ids.add(stringValue(item.get("pid")));
        }
        Collections.sort(ids);
        return ids.toString();
    }

    private static Map<String, Object> safePreferences(Map<String, Object> raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        String style = raw == null ? "casual" : stringValue(raw.get("styleId"));
        String season = raw == null ? "all" : stringValue(raw.get("season"));
        String gender = raw == null ? "any" : stringValue(raw.get("gender"));
        if (!OutfitEngine.STYLE_TAGS.containsKey(style)) style = "casual";
        if (!("all".equals(season) || "summer".equals(season)
                || "winter".equals(season) || "demi".equals(season))) season = "all";
        if (!("any".equals(gender) || "f".equals(gender) || "m".equals(gender))) gender = "any";
        result.put("styleId", style);
        result.put("season", season);
        result.put("gender", gender);
        result.put("updatedAt", raw == null ? 0L : positiveLong(raw.get("updatedAt")));
        return result;
    }

    private static long positiveLong(Object value) {
        if (value instanceof Number) return Math.max(0L, ((Number) value).longValue());
        try { return Math.max(0L, Long.parseLong(String.valueOf(value))); }
        catch (Exception ignored) { return 0L; }
    }

    private static String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map)) return null;
        return (Map<String, Object>) value;
    }

    private static List<Map<String, Object>> asMapList(Object value) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (!(value instanceof List)) return result;
        for (Object item : (List<?>) value) {
            Map<String, Object> map = asMap(item);
            if (map != null) result.add(map);
        }
        return result;
    }

    private static Map<String, Object> toJavaMap(JSONObject value) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (value == null) return result;
        java.util.Iterator<String> keys = value.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            result.put(key, toJavaValue(value.opt(key)));
        }
        return result;
    }

    private static Object toJavaValue(Object value) {
        if (value == null || value == JSONObject.NULL) return null;
        if (value instanceof JSONObject) return toJavaMap((JSONObject) value);
        if (value instanceof JSONArray) {
            JSONArray array = (JSONArray) value;
            List<Object> result = new ArrayList<>(array.length());
            for (int i = 0; i < array.length(); i++) result.add(toJavaValue(array.opt(i)));
            return result;
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static Object toJsonValue(Object value) throws Exception {
        if (value == null) return JSONObject.NULL;
        if (value instanceof Map) {
            JSONObject result = new JSONObject();
            for (Map.Entry<String, Object> entry : ((Map<String, Object>) value).entrySet()) {
                result.put(entry.getKey(), toJsonValue(entry.getValue()));
            }
            return result;
        }
        if (value instanceof List) {
            JSONArray result = new JSONArray();
            for (Object item : (List<?>) value) result.put(toJsonValue(item));
            return result;
        }
        return value;
    }

    private static JSONArray mergeItems(JSONArray first, JSONArray second) {
        LinkedHashMap<String, JSONObject> byId = new LinkedHashMap<>();
        addItems(byId, first);
        addItems(byId, second);
        JSONArray result = new JSONArray();
        for (JSONObject value : byId.values()) result.put(value);
        return result;
    }

    private static void addItems(LinkedHashMap<String, JSONObject> target, JSONArray source) {
        if (source == null) return;
        for (int i = 0; i < source.length() && target.size() < MAX_ITEMS; i++) {
            JSONObject value = source.optJSONObject(i);
            if (value == null) continue;
            String pid = value.optString("pid", "").trim();
            if (pid.isEmpty() || pid.length() > 96 || target.containsKey(pid)) continue;
            target.put(pid, normalizedItem(value));
        }
    }

    private static JSONArray sanitizeItems(JSONArray source, int cap) {
        JSONArray normalized = mergeItems(source, null);
        return normalized.length() > cap ? firstItems(normalized, cap) : normalized;
    }

    private static JSONArray firstItems(JSONArray values, int cap) {
        JSONArray result = new JSONArray();
        for (int i = 0; i < values.length() && i < cap; i++) result.put(values.opt(i));
        return result;
    }

    private static JSONObject normalizedItem(JSONObject value) {
        JSONObject item = new JSONObject();
        try {
            item.put("cat", safeText(value.optString("cat", "X"), 8));
            item.put("name", safeText(value.optString("name", ""), 180));
            item.put("brand", safeText(value.optString("brand", ""), 120));
            item.put("price", Math.max(0, Math.min(100000000, value.optInt("price", 0))));
            item.put("tags", safeText(value.optString("tags", ""), 256));
            item.put("gender", safeText(value.optString("gender", "u"), 8));
            item.put("season", safeText(value.optString("season", "all"), 12));
            item.put("pid", safeText(value.optString("pid", ""), 96));
            item.put("color", safeText(value.optString("color", ""), 48));
            item.put("search", safeText(value.optString("search", ""), 180));
        } catch (Exception ignored) {}
        return item;
    }

    private static JSONArray sanitizeOutfits(JSONArray source) {
        JSONArray result = new JSONArray();
        if (source == null) return result;
        Set<String> signatures = new HashSet<>();
        for (int i = 0; i < source.length() && result.length() < MAX_OUTFITS; i++) {
            JSONObject value = source.optJSONObject(i);
            if (value == null) continue;
            JSONArray items = sanitizeItems(value.optJSONArray("items"), 20);
            if (items.length() == 0) continue;
            String styleId = safeText(value.optString("styleId", ""), 40);
            String signature = outfitSignature(styleId, items);
            if (!signatures.add(signature)) continue;
            JSONObject outfit = new JSONObject();
            try {
                String id = safeText(value.optString("id", ""), 96);
                outfit.put("id", id.isEmpty() ? UUID.randomUUID().toString() : id);
                outfit.put("styleId", styleId);
                outfit.put("styleName", safeText(value.optString("styleName", ""), 100));
                outfit.put("savedAt", Math.max(0, value.optLong("savedAt", 0)));
                outfit.put("items", items);
                result.put(outfit);
            } catch (Exception ignored) {}
        }
        return result;
    }

    private static JSONArray mergeOutfits(JSONArray first, JSONArray second) {
        JSONArray combined = new JSONArray();
        if (first != null) for (int i = 0; i < first.length(); i++) combined.put(first.opt(i));
        if (second != null) for (int i = 0; i < second.length(); i++) combined.put(second.opt(i));
        return sanitizeOutfits(combined);
    }

    private static String outfitSignature(String styleId, JSONArray items) {
        List<String> ids = new ArrayList<>();
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.optJSONObject(i);
                if (item != null) ids.add(item.optString("pid", ""));
            }
        }
        Collections.sort(ids);
        return (styleId == null ? "" : styleId) + "|" + ids.toString();
    }

    private static JSONObject sanitizePreferences(JSONObject raw) {
        JSONObject result = new JSONObject();
        String styleId = raw == null ? "casual" : raw.optString("styleId", "casual");
        String season = raw == null ? "all" : raw.optString("season", "all");
        String gender = raw == null ? "any" : raw.optString("gender", "any");
        if (!OutfitEngine.STYLE_TAGS.containsKey(styleId)) styleId = "casual";
        if (!("all".equals(season) || "summer".equals(season)
                || "winter".equals(season) || "demi".equals(season))) season = "all";
        if (!("any".equals(gender) || "f".equals(gender) || "m".equals(gender))) gender = "any";
        try {
            result.put("styleId", styleId);
            result.put("season", season);
            result.put("gender", gender);
            result.put("updatedAt", raw == null ? 0 : Math.max(0, raw.optLong("updatedAt", 0)));
        } catch (Exception ignored) {}
        return result;
    }

    private static String safeText(String value, int max) {
        if (value == null) return "";
        String text = value.trim();
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static final class SyncException extends Exception {
        final int status;
        SyncException(int status, String message) {
            super(message);
            this.status = status;
        }
    }
}
