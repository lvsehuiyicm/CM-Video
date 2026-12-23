package com.github.catvod.crawler.js;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.*;

public class CategoryPageTest {
    private static final String ITEM = "[{\"vod_id\":\"123\"}]";

    @Test public void echoedPageWithItemsHasUnknownTotal() throws Exception {
        for (String pg : new String[]{"1", "2"}) {
            String input = "{\"page\":\"" + pg + "\",\"pagecount\":\"" + pg + "\",\"list\":" + ITEM + "}";
            JSONObject result = new JSONObject(Json.categoryPage(input, pg));
            assertFalse(result.has("pagecount"));
            assertEquals(pg, result.getString("page"));
            assertEquals("123", result.getJSONArray("list").getJSONObject(0).getString("vod_id"));
        }
    }

    @Test public void preservesExplicitCountsEmptyAndUnidentifiablePages() {
        for (String extra : new String[]{"\"pagecount\":1,\"list\":" + ITEM,
                "\"pagecount\":\"4\",\"list\":" + ITEM, "\"pagecount\":\"1\",\"total\":1,\"list\":" + ITEM,
                "\"pagecount\":\"1\",\"limit\":5,\"list\":" + ITEM, "\"pagecount\":\"1\",\"list\":[]",
                "\"pagecount\":\"1\",\"list\":[{}]"}) {
            String input = "{\"page\":\"1\"," + extra + "}";
            assertEquals(input, Json.categoryPage(input, "1"));
        }
    }
}
