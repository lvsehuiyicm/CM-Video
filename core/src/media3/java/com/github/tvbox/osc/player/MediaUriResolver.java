package com.github.tvbox.osc.player;

/** Uses the URL resolver belonging to the selected playback engine. */
public final class MediaUriResolver {
    private MediaUriResolver() {}

    public static String resolve(String baseUri, String referenceUri) {
        return androidx.media3.common.util.UriUtil.resolve(baseUri, referenceUri);
    }
}
