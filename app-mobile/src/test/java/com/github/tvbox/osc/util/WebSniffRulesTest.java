package com.github.tvbox.osc.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;

import org.junit.After;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class WebSniffRulesTest {
    @After public void reset() {
        WebSniffRules.load(null);
    }

    @Test public void modernRegexUsesOrAndCandidateHostInsteadOfPageHost() {
        WebSniffRules.Snapshot rules = load("[{'hosts':['cdn.example'],'regex':['/signed/','[?&]format=movie'] }]");
        assertTrue(rules.isVideo("https://page.example/watch", "https://cdn.example/signed/123"));
        assertTrue(rules.isVideo("https://page.example/watch", "https://cdn.example/file?format=movie"));
        assertFalse(rules.isVideo("https://cdn.example/watch", "https://other.example/signed/123"));
        assertFalse(rules.isVideo("https://page.example/watch", "https://cdn.example/file"));
    }

    @Test public void modernHostsSupportRegexAndFirstMatchingRuleWins() {
        WebSniffRules.Snapshot rules = load("[{'hosts':['cdn[0-9]+[.]example,.*'],'regex':['/first/']},"
                + "{'hosts':['example'],'regex':['/second/']}]");
        assertTrue(rules.isVideo("https://page.example", "https://cdn23.example/first/movie"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn23.example/second/movie"));
        assertTrue(rules.isVideo("https://page.example", "https://media.example/second/movie"));
    }

    @Test public void nestedUrlHostSelectsModernRulesIncludingPageScripts() {
        WebSniffRules.Snapshot rules = load("[{'hosts':['video.example'],'regex':['proxy'],'script':['first()','second()'],"
                + "'click':['#play','.resume']}]");
        String page = "https://parser.example/proxy?url=https%3A%2F%2Fvideo.example%2Fwatch%3Fid%3D2";
        assertTrue(rules.isVideo("https://page.example", page));
        assertEquals(Arrays.asList("first()", "second()"), rules.scripts(page));
        assertEquals(Arrays.asList("#play", ".resume"), rules.clicks(page));
        assertEquals(Collections.emptyList(), rules.scripts("https://other.example/watch"));
    }

    @Test public void excludesOverrideRecognitionUsingLiteralOrRegex() {
        WebSniffRules.Snapshot rules = load("[{'hosts':['cdn.example'],'regex':['movie'],"
                + "'exclude':['/trailer/','[?&]ad=[0-9]+']}]");
        assertTrue(rules.isExcluded("https://page.example", "https://cdn.example/trailer/movie.mp4"));
        assertTrue(rules.isExcluded("https://page.example", "https://cdn.example/movie.mp4?ad=12"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/movie.mp4?ad=12"));
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/movie.mp4?main=1"));
    }

    @Test public void invalidModernPatternsDoNotPreventOtherMatches() {
        WebSniffRules.Snapshot rules = load("[{'hosts':['[','cdn.example'],'regex':['[','[?&]type=video'],"
                + "'exclude':['(','/advert/']}]");
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/file?type=video"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/advert/file?type=video"));
    }

    @Test public void regexMetacharactersAlsoMatchAsLiteralText() {
        WebSniffRules.Snapshot rules = load("[{'hosts':['cdn.example'],'regex':['token[1]'],"
                + "'exclude':['ads[1]']}]");
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/stream?token[1]=yes"));
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/stream?token1=yes"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/stream?token[1]=yes&ads[1]=yes"));
    }

    @Test public void scriptAndClickSelectionStopsAtFirstMatchingRule() {
        WebSniffRules.Snapshot rules = load("[{'hosts':['page.example'],'script':['first()','second()'],'click':['#first']},"
                + "{'hosts':['example'],'script':['later()'],'click':['#later']}]");
        assertEquals(Arrays.asList("first()", "second()"), rules.scripts("https://page.example/watch"));
        assertEquals(Collections.singletonList("#first"), rules.clicks("https://page.example/watch"));
    }

    @Test public void legacyRulesRequireEveryTermInOneGroupAndAnyCompleteGroup() {
        WebSniffRules.Snapshot rules = load("[{'host':'page.example','rule':['/stream','token=']},"
                + "{'host':'page.example','rule':['/special/']}]");
        assertTrue(rules.isVideo("https://page.example/watch", "https://cdn.example/stream?token=123"));
        assertFalse(rules.isVideo("https://page.example/watch", "https://cdn.example/stream"));
        assertTrue(rules.isVideo("https://page.example/watch", "https://cdn.example/special/movie"));
        assertFalse(rules.isVideo("https://other.example/watch", "https://page.example/special/movie"));
    }

    @Test public void legacyFilterGroupsUsePageHostAndExcludeAcceptedCandidates() {
        WebSniffRules.Snapshot rules = load("[{'host':'page.example','rule':['movie'],'filter':['/ad/','pre=1']},"
                + "{'host':'page.example','filter':['/trailer/']}]");
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/ad/movie"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/ad/movie?pre=1"));
        assertTrue(rules.isExcluded("https://page.example", "https://cdn.example/trailer/movie"));
        assertFalse(rules.isExcluded("https://other.example", "https://cdn.example/trailer/movie"));
    }

    @Test public void legacyWildcardIsOnlyFallbackWhenNoPageRecognitionRuleExists() {
        WebSniffRules.Snapshot rules = load("[{'host':'*','rule':['fallback']},"
                + "{'host':'page.example','rule':['specific']},"
                + "{'host':'filters.example','filter':['advert']}]");
        assertTrue(rules.isVideo("https://other.example", "https://cdn.example/fallback"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/fallback"));
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/specific"));
        assertTrue(rules.isVideo("https://filters.example", "https://cdn.example/fallback"));
    }

    @Test public void invalidLegacyGroupIsIgnoredWithoutDroppingItsAndConstraint() {
        WebSniffRules.Snapshot rules = load("[{'host':'page.example','rule':['movie','[']},"
                + "{'host':'page.example','rule':['/valid/']},"
                + "{'host':'page.example','filter':['/valid/','[']}]");
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/movie"));
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/valid/stream"));
    }

    @Test public void playlistAdDirectivesAreNotMediaRecognitionExpressions() {
        WebSniffRules.Snapshot rules = load("[{'hosts':['cdn.example'],'regex':['#EXTINF',"
                + "'#EXT-X-CUE-OUT','8.25','/real-stream']}]");
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/file?duration=8.25"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/file#EXTINF"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/file#EXT-X-CUE-OUT"));
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/real-stream"));
    }

    @Test public void snapshotsAreImmutableAndSurviveConfigurationReplacement() {
        JsonArray source = JsonParser.parseString("[{'hosts':['example'],'regex':['movie'],"
                + "'script':['play()'],'click':['#play']}]").getAsJsonArray();
        WebSniffRules.load(source);
        WebSniffRules.Snapshot first = WebSniffRules.snapshot();
        source.get(0).getAsJsonObject().getAsJsonArray("regex").add("other");
        assertFalse(first.isVideo("https://page.example", "https://cdn.example/other"));
        try {
            first.scripts("https://page.example").add("mutated()");
            fail("Scripts must be immutable");
        } catch (UnsupportedOperationException expected) {
            // Session snapshots cannot be changed through the public lists.
        }
        WebSniffRules.load(null);
        assertTrue(first.isVideo("https://page.example", "https://cdn.example/movie"));
        assertFalse(WebSniffRules.snapshot().isVideo("https://page.example", "https://cdn.example/movie"));
        assertEquals(Collections.emptyList(), WebSniffRules.snapshot().clicks("https://page.example"));
    }

    @Test public void malformedEntriesDoNotStopSubsequentValidRules() {
        WebSniffRules.Snapshot rules = load("[null,42,[],{'hosts':null,'regex':{}},"
                + "{'hosts':[null,{},'cdn.example'],'regex':[null,{},'movie']}]");
        assertTrue(rules.isVideo("https://page.example", "https://cdn.example/movie"));
        assertFalse(rules.isVideo(null, null));
        assertFalse(rules.isExcluded(null, null));
        assertEquals(Collections.emptyList(), rules.scripts("not a URI"));
    }

    @Test public void adsMatchOnlyCandidateHostUsingSubstringOrRegex() {
        WebSniffRules.load(null, JsonParser.parseString("['ads.example','^tracker[0-9]+[.]example$', '[']").getAsJsonArray());
        WebSniffRules.Snapshot rules = WebSniffRules.snapshot();
        assertTrue(rules.isAd("https://static.ads.example/ad.mp4"));
        assertTrue(rules.isAd("https://tracker12.example/movie.mp4"));
        assertFalse(rules.isAd("https://cdn.example/ads.example/movie.mp4"));
        assertFalse(rules.isAd("https://page.example/watch?url=https://ads.example/ad.mp4"));
        assertFalse(rules.isAd(null));
        WebSniffRules.load(null);
        assertFalse(WebSniffRules.snapshot().isAd("https://ads.example/ad.mp4"));
        assertTrue(rules.isAd("https://ads.example/ad.mp4"));
    }

    @Test public void explicitEmptyConfigurationClearsRulesAndAdsForNewSessions() {
        WebSniffRules.load(JsonParser.parseString("[{'hosts':['example'],'regex':['movie'],"
                + "'exclude':['trailer'],'script':['play()'],'click':['#play']}]").getAsJsonArray(),
                JsonParser.parseString("['ads.example']").getAsJsonArray());
        WebSniffRules.load(new JsonArray(), new JsonArray());
        WebSniffRules.Snapshot rules = WebSniffRules.snapshot();
        assertFalse(rules.isVideo("https://page.example", "https://cdn.example/movie"));
        assertFalse(rules.isExcluded("https://page.example", "https://cdn.example/trailer"));
        assertFalse(rules.isAd("https://ads.example/movie"));
        assertEquals(Collections.emptyList(), rules.scripts("https://page.example"));
        assertEquals(Collections.emptyList(), rules.clicks("https://page.example"));
    }

    @Test public void hostAndAdPatternsRequireWholeMatchButMediaPatternsFindSubstrings() {
        WebSniffRules.load(JsonParser.parseString("[{'hosts':['cdn[0-9]+'],'regex':['stream']},"
                + "{'hosts':['cdn[0-9]+[.]example,.*'],'regex':['id=[0-9]+'],'exclude':['ad=[0-9]+']}]").getAsJsonArray(),
                JsonParser.parseString("['tracker[0-9]+']").getAsJsonArray());
        WebSniffRules.Snapshot rules = WebSniffRules.snapshot();
        assertFalse(rules.isVideo("https://page.example", "https://cdn12.example/stream"));
        assertTrue(rules.isVideo("https://page.example", "https://cdn12.example/file?id=123&more=1"));
        assertFalse(rules.isVideo("https://page.example", "https://cdn12.example/file?id=123&ad=2&more=1"));
        assertFalse(rules.isAd("https://tracker12.example/movie"));
        assertTrue(rules.isAd("https://tracker12/movie"));
    }

    private static WebSniffRules.Snapshot load(String json) {
        WebSniffRules.load(JsonParser.parseString(json).getAsJsonArray());
        return WebSniffRules.snapshot();
    }
}
