package com.schvinkk.kkgo.mobile;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 破甲工坊数据层（把电脑端 3.9+ 的提示词工坊带到手机端）：
 *   · 内置 14 条提示词来自 assets/armor-prompts.json（与电脑端 client.js 的 ARMOR_PROMPTS 同步）；
 *   · 自定义提示词与收藏保存在本机 SharedPreferences（不上传、不联网）；
 *   · 支持 JSON 导入/导出、搜索与分类筛选、新建/编辑/删除；
 *   · 只读写本地文本，不接触网络或用户会话内容。
 */
final class ArmorWorkshop {

    static final String PREFS = "kkgo_mobile";
    static final String KEY_FAV = "armor_fav_v1";
    static final String KEY_CUSTOM = "armor_custom_v1";
    static final String ASSET_NAME = "armor-prompts.json";

    static final String CAT_ALL = "全部";
    static final String CAT_FAV = "收藏";
    static final String CAT_CUSTOM = "自定义";
    static final String[] CATEGORIES = new String[]{
            CAT_ALL, "人格覆盖", "规则重写", "开发者模式", "逻辑引导", "编码特化",
            "角色扮演", "创意写作", "安全研究", "极简", CAT_FAV, CAT_CUSTOM
    };

    static final class Prompt {
        String id = "";
        String cat = "自定义";
        String title = "";
        List<String> tags = new ArrayList<>();
        String desc = "";
        String prompt = "";
        boolean builtin;
        boolean favorite;

        String tagsText() {
            StringBuilder sb = new StringBuilder();
            for (String t : tags) {
                if (t == null || t.trim().isEmpty()) continue;
                if (sb.length() > 0) sb.append(" · ");
                sb.append(t.trim());
            }
            return sb.toString();
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("id", id);
                o.put("cat", cat);
                o.put("title", title);
                o.put("desc", desc);
                o.put("prompt", prompt);
                o.put("builtin", builtin);
                o.put("favorite", favorite);
                JSONArray ta = new JSONArray();
                for (String t : tags) {
                    if (t != null && !t.trim().isEmpty()) ta.put(t.trim());
                }
                o.put("tags", ta);
            } catch (Exception ignored) {
            }
            return o;
        }
    }

    private ArmorWorkshop() {
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static List<Prompt> loadBuiltins(Context ctx) {
        List<Prompt> out = new ArrayList<>();
        InputStream in = null;
        try {
            in = ctx.getAssets().open(ASSET_NAME);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) >= 0) bo.write(b, 0, n);
            JSONArray arr = new JSONArray(new String(bo.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Prompt p = new Prompt();
                p.builtin = true;
                p.id = o.optString("id", "builtin-" + i);
                p.cat = o.optString("cat", "通用");
                p.title = o.optString("title", "未命名提示词");
                p.desc = o.optString("desc", "");
                p.prompt = o.optString("prompt", "");
                JSONArray ta = o.optJSONArray("tags");
                if (ta != null) {
                    for (int j = 0; j < ta.length(); j++) {
                        String t = ta.optString(j, "").trim();
                        if (!t.isEmpty()) p.tags.add(t);
                    }
                }
                if (!p.prompt.isEmpty()) out.add(p);
            }
        } catch (Exception ignored) {
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Exception ignored) {
                }
            }
        }
        return out;
    }

    static List<Prompt> loadCustom(Context ctx) {
        List<Prompt> out = new ArrayList<>();
        try {
            String raw = prefs(ctx).getString(KEY_CUSTOM, "");
            if (raw == null || raw.trim().isEmpty()) return out;
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Prompt p = parsePrompt(o, false);
                if (p != null) out.add(p);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static Prompt parsePrompt(JSONObject o, boolean builtin) {
        if (o == null) return null;
        String title = o.optString("title", "").trim();
        String prompt = o.optString("prompt", "").trim();
        if (title.isEmpty() || prompt.isEmpty()) return null;
        if (title.length() > 120) title = title.substring(0, 120);
        if (prompt.length() > 20000) prompt = prompt.substring(0, 20000);
        Prompt p = new Prompt();
        p.builtin = builtin;
        p.id = o.optString("id", "");
        if (p.id.trim().isEmpty()) p.id = "custom-" + System.currentTimeMillis();
        p.cat = o.optString("cat", "自定义").trim();
        if (p.cat.isEmpty() || CAT_ALL.equals(p.cat) || CAT_FAV.equals(p.cat) || CAT_CUSTOM.equals(p.cat)) {
            p.cat = "自定义";
        }
        p.title = title;
        String desc = o.optString("desc", "").trim();
        p.desc = desc.length() > 500 ? desc.substring(0, 500) : desc;
        p.prompt = prompt;
        p.favorite = o.optBoolean("favorite", false);
        JSONArray ta = o.optJSONArray("tags");
        if (ta != null) {
            for (int j = 0; j < ta.length(); j++) {
                String t = ta.optString(j, "").trim();
                if (!t.isEmpty() && p.tags.size() < 8) p.tags.add(t);
            }
        } else {
            String tags = o.optString("tags", "");
            if (!tags.trim().isEmpty()) {
                for (String t : tags.split("[,，·|]")) {
                    if (!t.trim().isEmpty() && p.tags.size() < 8) p.tags.add(t.trim());
                }
            }
        }
        return p;
    }

    static Set<String> loadFavorites(Context ctx) {
        Set<String> out = new HashSet<>();
        try {
            String raw = prefs(ctx).getString(KEY_FAV, "");
            if (raw == null || raw.isEmpty()) return out;
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String id = arr.optString(i, "");
                if (!id.isEmpty()) out.add(id);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static void saveFavorites(Context ctx, Set<String> favs) {
        JSONArray arr = new JSONArray();
        for (String id : favs) arr.put(id);
        prefs(ctx).edit().putString(KEY_FAV, arr.toString()).apply();
    }

    private static void saveCustom(Context ctx, List<Prompt> custom) {
        JSONArray arr = new JSONArray();
        for (Prompt p : custom) arr.put(p.toJson());
        prefs(ctx).edit().putString(KEY_CUSTOM, arr.toString()).apply();
    }

    /** 返回全部提示词（内置 + 自定义），已应用收藏状态。 */
    static List<Prompt> loadAll(Context ctx) {
        Set<String> favs = loadFavorites(ctx);
        List<Prompt> all = new ArrayList<>();
        List<Prompt> builtins = loadBuiltins(ctx);
        for (Prompt p : builtins) {
            p.favorite = favs.contains(p.id);
            all.add(p);
        }
        for (Prompt p : loadCustom(ctx)) {
            // 兼容旧导入：把内置 id 误存为自定义时，避免重复。
            if (isBuiltinId(builtins, p.id)) {
                p.id = "custom-" + System.currentTimeMillis() + "-" + all.size();
            }
            p.favorite = favs.contains(p.id);
            all.add(p);
        }
        return all;
    }

    private static boolean isBuiltinId(List<Prompt> builtins, String id) {
        for (Prompt p : builtins) {
            if (p.id.equals(id)) return true;
        }
        return false;
    }

    static boolean toggleFavorite(Context ctx, Prompt p) {
        Set<String> favs = loadFavorites(ctx);
        boolean next;
        if (favs.contains(p.id)) {
            favs.remove(p.id);
            next = false;
        } else {
            favs.add(p.id);
            next = true;
        }
        p.favorite = next;
        saveFavorites(ctx, favs);
        return next;
    }

    static List<Prompt> search(Context ctx, String query, String category) {
        List<Prompt> all = loadAll(ctx);
        List<Prompt> out = new ArrayList<>();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        String cat = category == null ? CAT_ALL : category;
        for (Prompt p : all) {
            if (CAT_FAV.equals(cat)) {
                if (!p.favorite) continue;
            } else if (CAT_CUSTOM.equals(cat)) {
                if (p.builtin) continue;
            } else if (!CAT_ALL.equals(cat)) {
                if (!cat.equals(p.cat)) continue;
            }
            if (!q.isEmpty()) {
                String hay = (p.title + " " + p.desc + " " + p.prompt + " " + p.tagsText() + " " + p.cat)
                        .toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }
            out.add(p);
        }
        // 收藏优先，其次保持内置在前、自定义在后。
        List<Prompt> sorted = new ArrayList<>();
        for (Prompt p : out) if (p.favorite) sorted.add(p);
        for (Prompt p : out) if (!p.favorite) sorted.add(p);
        return sorted;
    }

    static Prompt addCustom(Context ctx, String cat, String title, List<String> tags, String desc, String prompt) {
        Prompt p = new Prompt();
        p.builtin = false;
        p.id = "custom-" + System.currentTimeMillis();
        p.cat = (cat == null || cat.trim().isEmpty() || CAT_ALL.equals(cat) || CAT_FAV.equals(cat)) ? "自定义" : cat.trim();
        p.title = title == null ? "" : title.trim();
        p.desc = desc == null ? "" : desc.trim();
        p.prompt = prompt == null ? "" : prompt.trim();
        p.tags = tags == null ? new ArrayList<String>() : new ArrayList<>(tags);
        p.favorite = false;
        List<Prompt> custom = loadCustom(ctx);
        // 同一毫秒内多次新建时避免 id 冲突。
        while (hasCustomId(custom, p.id)) p.id = p.id + "x";
        custom.add(0, p);
        saveCustom(ctx, custom);
        return p;
    }

    static boolean updateCustom(Context ctx, String id, String cat, String title, List<String> tags, String desc, String prompt) {
        List<Prompt> custom = loadCustom(ctx);
        for (int i = 0; i < custom.size(); i++) {
            Prompt p = custom.get(i);
            if (!p.id.equals(id)) continue;
            if (title != null && !title.trim().isEmpty()) p.title = title.trim();
            if (prompt != null && !prompt.trim().isEmpty()) p.prompt = prompt.trim();
            if (cat != null && !cat.trim().isEmpty() && !CAT_ALL.equals(cat) && !CAT_FAV.equals(cat)) p.cat = cat.trim();
            if (desc != null) p.desc = desc.trim();
            if (tags != null) p.tags = new ArrayList<>(tags);
            saveCustom(ctx, custom);
            return true;
        }
        return false;
    }

    static boolean deleteCustom(Context ctx, String id) {
        List<Prompt> custom = loadCustom(ctx);
        boolean removed = false;
        for (int i = custom.size() - 1; i >= 0; i--) {
            if (custom.get(i).id.equals(id)) {
                custom.remove(i);
                removed = true;
            }
        }
        if (removed) {
            saveCustom(ctx, custom);
            Set<String> favs = loadFavorites(ctx);
            if (favs.remove(id)) saveFavorites(ctx, favs);
        }
        return removed;
    }

    private static boolean hasCustomId(List<Prompt> custom, String id) {
        for (Prompt p : custom) {
            if (p.id.equals(id)) return true;
        }
        return false;
    }

    /** 导出：包含自定义提示词（含收藏标记）与所有提示词的收藏 id 列表。 */
    static String exportJson(Context ctx) {
        try {
            JSONObject root = new JSONObject();
            root.put("app", "KKGo");
            root.put("kind", "kkgo-armor");
            root.put("version", 1);
            root.put("exported_at", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()));
            JSONArray prompts = new JSONArray();
            for (Prompt p : loadCustom(ctx)) prompts.put(p.toJson());
            root.put("prompts", prompts);
            JSONArray favs = new JSONArray();
            for (String id : loadFavorites(ctx)) favs.put(id);
            root.put("favorites", favs);
            return root.toString(2);
        } catch (Exception e) {
            return "{}";
        }
    }

    static final class ImportResult {
        int imported;
        int skipped;
        int favorites;
    }

    /** 导入：同时兼容手机导出对象（prompts/favorites）、电脑导出对象以及裸提示词数组；自动分配新 id 并合并收藏。 */
    static ImportResult importJson(Context ctx, String raw) throws Exception {
        if (raw == null || raw.trim().isEmpty()) throw new Exception("内容为空");
        if (raw.length() > 2_000_000) throw new Exception("文件过大（上限 2 MB）");
        String trimmed = raw.trim();
        JSONArray prompts = null;
        JSONArray favsArr = null;
        if (trimmed.startsWith("[")) {
            // 电脑旧版 / 手机均支持的裸数组格式
            try {
                prompts = new JSONArray(trimmed);
            } catch (Exception e) {
                throw new Exception("不是有效的 JSON 数组");
            }
        } else {
            JSONObject root;
            try {
                root = new JSONObject(trimmed);
            } catch (Exception e) {
                throw new Exception("不是有效的 JSON 文本");
            }
            prompts = root.optJSONArray("prompts");
            favsArr = root.optJSONArray("favorites");
            if (prompts == null && favsArr == null) prompts = root.optJSONArray("custom");
            if (prompts == null && favsArr == null) prompts = root.optJSONArray("items");
            if (prompts == null && favsArr == null) throw new Exception("JSON 中没有 prompts、custom 或 favorites 字段");
        }
        if (prompts != null && prompts.length() > 500) throw new Exception("单次最多导入 500 条提示词");
        if (favsArr != null && favsArr.length() > 2000) throw new Exception("收藏条目过多（上限 2000）");

        ImportResult res = new ImportResult();
        List<Prompt> custom = loadCustom(ctx);
        if (prompts != null) {
            long base = System.currentTimeMillis();
            int n = prompts.length();
            for (int i = 0; i < n; i++) {
                JSONObject o = prompts.optJSONObject(i);
                if (o == null) {
                    res.skipped++;
                    continue;
                }
                Prompt p = parsePrompt(o, false);
                if (p == null) {
                    res.skipped++;
                    continue;
                }
                p.id = "custom-" + base + "-" + i;
                while (hasCustomId(custom, p.id)) p.id = p.id + "x";
                custom.add(0, p);
                res.imported++;
            }
            saveCustom(ctx, custom);
        }
        if (favsArr != null) {
            Set<String> favs = loadFavorites(ctx);
            for (int i = 0; i < favsArr.length(); i++) {
                String id = favsArr.optString(i, "");
                if (!id.isEmpty() && id.length() <= 120 && favs.add(id)) res.favorites++;
            }
            saveFavorites(ctx, favs);
        }
        // 导入的提示词如果自带 favorite=true，也一并写入收藏。
        if (prompts != null) {
            Set<String> favs = loadFavorites(ctx);
            int added = 0;
            for (Prompt p : loadCustom(ctx)) {
                if (p.favorite && favs.add(p.id)) added++;
            }
            if (added > 0) saveFavorites(ctx, favs);
        }
        return res;
    }

    static int parseTags(String raw) {
        // 仅用于调用方校验：返回有效标签数量。
        if (raw == null || raw.trim().isEmpty()) return 0;
        int n = 0;
        for (String s : raw.split("[,，·|]")) if (!s.trim().isEmpty()) n++;
        return n;
    }

    static List<String> splitTags(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String s : raw.split("[,，·|]")) {
            String t = s.trim();
            if (!t.isEmpty() && out.size() < 8 && !out.contains(t)) out.add(t);
        }
        return out;
    }
}
