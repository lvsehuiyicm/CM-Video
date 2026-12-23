package com.github.tvbox.osc.mobile.bootstrap;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/** FFmpeg extends Media3; a linker rejection must not prevent the host UI from starting. */
final class OptionalFfmpegPreloader {
    private OptionalFfmpegPreloader() {}

    static void load(Function<String, String> pathFor, Consumer<String> loader,
                     BiConsumer<String, UnsatisfiedLinkError> onFailure) {
        for (String name : new String[]{"avutil", "swresample", "swscale", "avcodec", "avformat", "avfilter", "avdevice"}) {
            String path = pathFor.apply(name);
            if (path == null) continue;
            try {
                loader.accept(path);
            } catch (UnsatisfiedLinkError error) {
                // Media3's FfmpegLibrary independently reports whether the extension can load;
                // the platform renderers remain available when it cannot.
                onFailure.accept(name, error);
            }
        }
    }
}
