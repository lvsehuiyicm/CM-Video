package com.github.tvbox.osc.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Configuration rules for mobile web sniffing. A session retains its snapshot while a subsequent
 * configuration load atomically replaces the rules for new sessions. Modern rules use host scopes and
 * regular expressions; legacy rules keep their page-host scope and AND-within-a-group,
 * OR-between-groups semantics.
 */
public final class WebSniffRules {
    private static volatile Snapshot current = new Snapshot(Collections.emptyList(), Collections.emptyMap(), Collections.emptyList());

    private WebSniffRules() {}

    /** Passing null (including a configuration without rules) clears previous rules. */
    public static void load(JsonArray values) {
        load(values, null);
    }

    public static void load(JsonArray values, JsonArray ads) {
        List<ModernRule> modern = new ArrayList<>();
        Map<String, LegacyBuilder> legacy = new LinkedHashMap<>();
        if (values != null) {
            for (JsonElement value : values) {
                if (value == null || !value.isJsonObject()) continue;
                JsonObject object = value.getAsJsonObject();
                List<String> hosts = strings(object.get("hosts"));
                if (!hosts.isEmpty()) modern.add(new ModernRule(object, hosts));
                String host = string(object.get("host"));
                if (!host.isEmpty()) {
                    LegacyBuilder builder = legacy.get(host);
                    if (builder == null) legacy.put(host, builder = new LegacyBuilder());
                    JsonElement oldRules = object.get("rule");
                    builder.rulesDefined |= oldRules != null && oldRules.isJsonArray()
                            && oldRules.getAsJsonArray().size() > 0;
                    builder.rules.addAll(groups(object.get("rule")));
                    builder.filters.addAll(groups(object.get("filter")));
                }
            }
        }
        Map<String, LegacyRule> builtLegacy = new LinkedHashMap<>();
        for (Map.Entry<String, LegacyBuilder> entry : legacy.entrySet()) {
            builtLegacy.put(entry.getKey(), new LegacyRule(entry.getValue()));
        }
        current = new Snapshot(modern, builtLegacy, expressions(strings(ads), false));
    }

    public static Snapshot snapshot() {
        return current;
    }

    public static final class Snapshot {
        private final List<ModernRule> modern;
        private final Map<String, LegacyRule> legacy;
        private final List<Expression> ads;

        private Snapshot(List<ModernRule> modern, Map<String, LegacyRule> legacy, List<Expression> ads) {
            this.modern = immutable(modern);
            this.legacy = Collections.unmodifiableMap(new LinkedHashMap<>(legacy));
            this.ads = immutable(ads);
        }

        /** Ad host rules never match URL paths, queries, or nested player URLs. */
        public boolean isAd(String candidate) {
            String host = host(candidate);
            return !host.isEmpty() && matches(ads, host, true);
        }

        public boolean isExcluded(String pageUrl, String candidate) {
            if (candidate == null || candidate.isEmpty()) return false;
            ModernRule rule = modernRule(candidate);
            if (rule != null && matches(rule.exclude, candidate)) return true;
            LegacyRule old = legacy.get(host(pageUrl));
            return old != null && matchesGroups(old.filters, candidate);
        }

        /** Only configured recognition rules; the caller supplies its built-in media detection. */
        public boolean isVideo(String pageUrl, String candidate) {
            if (candidate == null || candidate.isEmpty() || isExcluded(pageUrl, candidate)) return false;
            ModernRule rule = modernRule(candidate);
            if (rule != null && matches(rule.regex, candidate)) return true;
            LegacyRule old = legacy.get(host(pageUrl));
            // An explicit rule for the page host shadows the legacy wildcard.
            if (old == null || !old.rulesDefined) old = legacy.get("*");
            return old != null && matchesGroups(old.rules, candidate);
        }

        public List<String> scripts(String pageUrl) {
            ModernRule rule = modernRule(pageUrl);
            return rule == null ? Collections.emptyList() : rule.scripts;
        }

        public List<String> clicks(String pageUrl) {
            ModernRule rule = modernRule(pageUrl);
            return rule == null ? Collections.emptyList() : rule.clicks;
        }

        private ModernRule modernRule(String url) {
            URI uri = uri(url);
            String host = host(uri);
            if (host.isEmpty()) return null;
            // Scope a rule to both this host and the embedded `url` host.
            String hosts = host + "," + host(nestedUrl(uri));
            for (ModernRule rule : modern) if (matches(rule.hosts, hosts, true)) return rule;
            return null;
        }
    }

    private static final class ModernRule {
        final List<Expression> hosts;
        final List<Expression> regex;
        final List<Expression> exclude;
        final List<String> scripts;
        final List<String> clicks;

        ModernRule(JsonObject object, List<String> hosts) {
            this.hosts = expressions(hosts, false);
            this.regex = expressions(strings(object.get("regex")), true);
            this.exclude = expressions(strings(object.get("exclude")), false);
            this.scripts = immutable(strings(object.get("script")));
            this.clicks = immutable(strings(object.get("click")));
        }
    }

    private static final class LegacyBuilder {
        final List<List<Pattern>> rules = new ArrayList<>();
        final List<List<Pattern>> filters = new ArrayList<>();
        boolean rulesDefined;
    }

    private static final class LegacyRule {
        final List<List<Pattern>> rules;
        final List<List<Pattern>> filters;
        final boolean rulesDefined;

        LegacyRule(LegacyBuilder builder) {
            rules = immutable(builder.rules);
            filters = immutable(builder.filters);
            rulesDefined = builder.rulesDefined;
        }
    }

    private static final class Expression {
        final String literal;
        final Pattern pattern;

        Expression(String value) {
            literal = value;
            Pattern compiled;
            try {
                compiled = Pattern.compile(value);
            } catch (PatternSyntaxException ignored) {
                compiled = null;
            }
            pattern = compiled;
        }

        boolean matches(String value, boolean wholePattern) {
            return value.contains(literal) || (pattern != null &&
                    (wholePattern ? pattern.matcher(value).matches() : pattern.matcher(value).find()));
        }
    }

    private static boolean matches(List<Expression> expressions, String value) {
        return matches(expressions, value, false);
    }

    private static boolean matches(List<Expression> expressions, String value, boolean wholePattern) {
        for (Expression expression : expressions) if (expression.matches(value, wholePattern)) return true;
        return false;
    }

    private static List<Expression> expressions(List<String> values, boolean mediaRules) {
        List<Expression> expressions = new ArrayList<>();
        for (String value : values) {
            if (!mediaRules || !isPlaylistAdRule(value)) expressions.add(new Expression(value));
        }
        return immutable(expressions);
    }

    private static List<List<Pattern>> groups(JsonElement value) {
        List<List<Pattern>> result = new ArrayList<>();
        if (value == null || !value.isJsonArray()) return result;
        List<String> flat = new ArrayList<>();
        for (JsonElement item : value.getAsJsonArray()) {
            if (item.isJsonArray()) addGroup(result, strings(item));
            else {
                String expression = string(item);
                if (!expression.isEmpty()) flat.add(expression);
            }
        }
        addGroup(result, flat);
        return result;
    }

    private static void addGroup(List<List<Pattern>> groups, List<String> values) {
        if (values.isEmpty()) return;
        List<Pattern> patterns = new ArrayList<>();
        for (String value : values) {
            try {
                patterns.add(Pattern.compile(value));
            } catch (PatternSyntaxException ignored) {
                // Dropping just one AND term would broaden the rule. Ignore this
                // group, while allowing subsequent independent groups to work.
                return;
            }
        }
        groups.add(immutable(patterns));
    }

    private static boolean matchesGroups(List<List<Pattern>> groups, String value) {
        for (List<Pattern> group : groups) {
            boolean matched = true;
            for (Pattern pattern : group) {
                if (!pattern.matcher(value).find()) {
                    matched = false;
                    break;
                }
            }
            if (matched) return true;
        }
        return false;
    }

    // Same classification as M3u8.isAd, without depending on Android playback classes.
    private static boolean isPlaylistAdRule(String value) {
        for (String tag : new String[]{"#EXT-X-DISCONTINUITY", "#EXTINF", "#EXT-X-ENDLIST", "#EXT-X-KEY",
                "#EXT-X-CUE-OUT", "#EXT-X-CUE-IN", "#EXT-X-DATERANGE"}) {
            if (value.contains(tag)) return true;
        }
        try {
            return Double.parseDouble(value) != 0;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static List<String> strings(JsonElement value) {
        List<String> result = new ArrayList<>();
        if (value == null || !value.isJsonArray()) return result;
        for (JsonElement item : value.getAsJsonArray()) {
            String text = string(item);
            if (!text.isEmpty()) result.add(text);
        }
        return result;
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : "";
    }

    private static URI uri(String value) {
        if (value == null || value.isEmpty()) return null;
        try {
            return URI.create(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String host(String url) {
        return host(uri(url));
    }

    private static String host(URI uri) {
        return uri == null || uri.getHost() == null ? "" : uri.getHost();
    }

    private static String nestedUrl(URI uri) {
        String query = uri.getRawQuery();
        if (query == null) return "";
        for (String parameter : query.split("&")) {
            int equals = parameter.indexOf('=');
            if (equals < 0) continue;
            try {
                if ("url".equals(URLDecoder.decode(parameter.substring(0, equals), "UTF-8"))) {
                    return URLDecoder.decode(parameter.substring(equals + 1), "UTF-8");
                }
            } catch (Exception ignored) {
                // A malformed query field must not disable rules for the outer host.
            }
        }
        return "";
    }

    private static <T> List<T> immutable(List<T> values) {
        return Collections.unmodifiableList(new ArrayList<>(values));
    }
}
