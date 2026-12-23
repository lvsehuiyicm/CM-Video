package com.github.tvbox.osc.bean;

import com.google.gson.annotations.SerializedName;
import com.google.gson.JsonElement;

import java.io.Serializable;
import java.util.ArrayList;

public class AbsSortJson implements Serializable {

    @SerializedName(value = "class")
    public ArrayList<AbsJsonClass> classes;

    @SerializedName(value = "list")
    public ArrayList<AbsJson.AbsJsonVod> list;

    public AbsSortXml toAbsSortXml() {
        AbsSortXml absSortXml = new AbsSortXml();
        MovieSort movieSort = new MovieSort();
        movieSort.sortList = new ArrayList<>();
        if (classes == null) {
            classes = new ArrayList<>();
        }
        for (AbsJsonClass cls : classes) {
            if (cls == null || cls.type_id == null || cls.type_name == null) {
                continue;
            }
            MovieSort.SortData sortData = new MovieSort.SortData();
            sortData.id = cls.type_id;
            sortData.name = cls.type_name;
            sortData.flag = cls.type_flag;
            sortData.style = cls.styleText();
            movieSort.sortList.add(sortData);
        }
        if (list != null && !list.isEmpty()) {
            Movie movie = new Movie();
            ArrayList<Movie.Video> videos = new ArrayList<>();
            for (AbsJson.AbsJsonVod vod : list) {
                videos.add(vod.toXmlVideo());
            }
            movie.videoList = videos;
            absSortXml.list = movie;
        } else {
            absSortXml.list = null;
        }
        absSortXml.classes = movieSort;
        return absSortXml;
    }

    public class AbsJsonClass implements Serializable {
        @SerializedName(value = "type_id", alternate = "id")
        public String type_id;
        @SerializedName(value = "type_name", alternate = "name")
        public String type_name;
        public String type_flag;
        /** 分类条目的 style；也兼容 TVBox 旧版 land/circle/ratio 写法。 */
        public JsonElement style;
        public Integer land;
        public Integer circle;
        public Float ratio;
        public Integer type_land;
        public Integer type_circle;
        public Float type_ratio;
        public String type_style;

        public String styleText() {
            if (style != null && !style.isJsonNull()) {
                if (style.isJsonPrimitive() && style.getAsJsonPrimitive().isString()) {
                    return style.getAsString();
                }
                return style.toString();
            }
            if (type_style != null && !type_style.trim().isEmpty()) return type_style;
            if (land != null || circle != null || ratio != null ||
                    type_land != null || type_circle != null || type_ratio != null) {
                return "{\"land\":" + (land != null ? land : (type_land == null ? 0 : type_land))
                        + ",\"circle\":" + (circle != null ? circle : (type_circle == null ? 0 : type_circle))
                        + ",\"ratio\":" + (ratio != null ? ratio : (type_ratio == null ? 0 : type_ratio)) + "}";
            }
            return "";
        }
    }

}
