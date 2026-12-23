package com.github.tvbox.osc.bean;

import com.thoughtworks.xstream.annotations.XStreamAlias;
import com.thoughtworks.xstream.annotations.XStreamAsAttribute;
import com.thoughtworks.xstream.annotations.XStreamConverter;
import com.thoughtworks.xstream.annotations.XStreamImplicit;
import com.thoughtworks.xstream.converters.extended.ToAttributedValueConverter;

import java.io.Serializable;
import java.util.List;

/**
 * @author pj567
 * @date :2020/12/18
 * @description:
 */
@XStreamAlias("list")
public class Movie implements Serializable {
    @XStreamAsAttribute
    public int page;
    @XStreamAsAttribute
    public int pagecount;//总页数
    @XStreamAsAttribute
    public int pagesize;
    @XStreamAsAttribute
    public int recordcount;//总条数
    @XStreamImplicit(itemFieldName = "video")
    public List<Video> videoList;

    @XStreamAlias("video")
    public static class Video implements Serializable {
        @XStreamAlias("last")//时间
        public String last;
        @XStreamAlias("id")//内容id
        public String id;
        @XStreamAlias("tid")//父级id
        public int tid;
        @XStreamAlias("name")//影片名称 <![CDATA[老爸当家]]>
        public String name;
        @XStreamAlias("type")//类型名称
        public String type;
        /*@XStreamAlias("dt")//视频分类 zuidam3u8,zuidall
        public String dt;*/
        @XStreamAlias("pic")//图片
        public String pic;
        @XStreamAlias("lang")//语言
        public String lang;
        @XStreamAlias("area")//地区
        public String area;
        @XStreamAlias("year")//年份
        public int year;
        @XStreamAlias("state")
        public String state;
        @XStreamAlias("note")//描述集数或者影片信息<![CDATA[共40集]]>
        public String note;
        @XStreamAlias("actor")//演员<![CDATA[张国立,蒋欣,高鑫,曹艳艳,王维维,韩丹彤,孟秀,王新]]>
        public String actor;
        @XStreamAlias("director")//导演<![CDATA[陈国星]]>
        public String director;
        @XStreamAlias("dl")
        public UrlBean urlBean;
        @XStreamAlias("des")
        public String des;// <![CDATA[权来]
        public String sourceKey;
        @XStreamAlias("tag")
        public String tag;
        /** JSON 源 vod_year 的非数值展示文本，例如“爆剧”“新剧”。 */
        public String yearText;
        @XStreamAlias("action")
        public String action;
        /** 结构化图文详情原文（vod_content_json） */
        public String contentJson;
        /** 列表项自带的展示风格，形如 {"type":"rect","ratio":1.33} 或 list */
        public String style;
        /** JSON 源 vod_flags/vodFlags 原文，详情页用于保留每集副标题与图片等增强字段 */
        public String episodeMetaJson;
        /** JSON 源 vod_play_detail/vodPlayDetail 原文，详情页用于切线路时动态切换简介 */
        public String playDetailJson;

        @XStreamAlias("dl")
        public static class UrlBean implements Serializable {
            @XStreamImplicit(itemFieldName = "dd")
            public List<UrlInfo> infoList;

            @XStreamAlias("dd")
            @XStreamConverter(value = ToAttributedValueConverter.class, strings = {"urls"})
            public static class UrlInfo implements Serializable {
                @XStreamAsAttribute
                public String flag;//zuidam3u8,zuidall(MP4)
                /** 源通过 vod_play_detail 为当前线路关联的详情 ID。 */
                public String linkedDetailId;
                // <![CDATA[第01集$http://video.zuidajiexi.com/20170825/txpkmcnK/index.m3u8#第02集$http://video.zuidajiexi.com/20170825/YOApVCHc/index.m3u8]]
                public String urls;
                public List<InfoBean> beanList;

                public static class InfoBean implements Serializable {
                    public String name;
                    public String url;
                    public String subtitle;
                    public String desc;
                    public String pic;
                    public String cover;

                    public InfoBean(String name, String url) {
                        this.name = name;
                        this.url = url;
                    }

                    public InfoBean(String name, String url, String subtitle, String desc, String pic, String cover) {
                        this.name = name;
                        this.url = url;
                        this.subtitle = subtitle;
                        this.desc = desc;
                        this.pic = pic;
                        this.cover = cover;
                    }

                }
            }

        }

    }

}
