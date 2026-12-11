package com.example

import com.example.domain.VideoLinkParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoLinkParserTest {

    @Test
    fun instagramEmbedDataEscapedTwice() {
        val html = """<script>window.__x = "{\"shortcode_media\":{\"video_url\":\"https:\\/\\/scontent.cdninstagram.com\\/v\\/reel.mp4?_nc_ht=x\\u0026oh=abc\"}}";</script>"""
        assertEquals(
            listOf("https://scontent.cdninstagram.com/v/reel.mp4?_nc_ht=x&oh=abc"),
            VideoLinkParser.instagramVideoUrls(html)
        )
    }

    @Test
    fun instagramVideoVersionsAndMeta() {
        val html = """{"video_versions":[{"type":101,"url":"https:\/\/cdn.ig\/a.mp4?x=1"}]}
            <meta property="og:video" content="https://cdn.ig/b.mp4?y=2&amp;z=3">"""
        assertEquals(
            listOf("https://cdn.ig/a.mp4?x=1", "https://cdn.ig/b.mp4?y=2&z=3"),
            VideoLinkParser.instagramVideoUrls(html)
        )
    }

    @Test
    fun tiktokPlayAddressFromPageData() {
        val html = """<script id="__UNIVERSAL_DATA_FOR_REHYDRATION__">{"video":{"playAddr":"https://v16-webapp.tiktok.com/video/tos/abc/?mime_type=video_mp4&br=1","downloadAddr":""}}</script>"""
        assertEquals(
            listOf("https://v16-webapp.tiktok.com/video/tos/abc/?mime_type=video_mp4&br=1"),
            VideoLinkParser.tiktokVideoUrls(html)
        )
    }

    @Test
    fun genericVideoTagsSkipStreams() {
        val html = """<video class="tgme_widget_message_video" src="https://cdn.telesco.pe/file/clip.mp4?token=1"></video>
            <source src="https://example.com/live/index.m3u8" type="application/x-mpegURL">"""
        assertEquals(listOf("https://cdn.telesco.pe/file/clip.mp4?token=1"), VideoLinkParser.genericVideoUrls(html))
    }

    @Test
    fun byteRangeRemovedAndRequestsRecognised() {
        assertEquals(
            "https://cdn.ig/v.mp4?efg=1&oh=2",
            VideoLinkParser.withoutByteRange("https://cdn.ig/v.mp4?efg=1&bytestart=0&byteend=9999&oh=2")
        )
        assertTrue(VideoLinkParser.looksLikeVideoRequest("https://v19.tiktokcdn.com/video/tos/x/?a=1"))
        assertTrue(VideoLinkParser.looksLikeVideoRequest("https://cdn.ig/x.mp4?bytestart=0"))
        assertFalse(VideoLinkParser.looksLikeVideoRequest("https://cdn.ig/x.jpg"))
        assertFalse(VideoLinkParser.looksLikeVideoRequest("https://cdn/x/index.m3u8"))
    }

    @Test
    fun telegramEmbed() {
        assertEquals("https://t.me/chefchannel/123?embed=1&mode=tme", VideoLinkParser.telegramEmbedUrl("https://t.me/chefchannel/123"))
        assertEquals(null, VideoLinkParser.telegramEmbedUrl("https://t.me/chefchannel"))
    }

    @Test
    fun extractorAnswers() {
        assertEquals(
            listOf("https://cobalt.example/tunnel?id=abc&exp=1"),
            VideoLinkParser.extractorResponseUrls("""{"status":"tunnel","url":"https://cobalt.example/tunnel?id=abc&exp=1","filename":"x.mp4"}""")
        )
        val picker = """{"status":"picker","picker":[{"type":"photo","url":"https://cdn/x.jpg"},{"type":"video","url":"https://cdn/v.mp4"}]}"""
        assertEquals("https://cdn/v.mp4", VideoLinkParser.extractorResponseUrls(picker).first())
        assertTrue(VideoLinkParser.extractorResponseUrls("""{"status":"error","error":{"code":"x"}}""").isEmpty())
        assertEquals(
            "https://dl.example/api?link=https%3A%2F%2Ft",
            VideoLinkParser.extractorTemplateUrl("https://dl.example/api?link={url}", "https%3A%2F%2Ft")
        )
        assertEquals(null, VideoLinkParser.extractorTemplateUrl("https://cobalt.example/", "x"))
    }

    @Test
    fun shareLinksNeedRedirect() {
        assertTrue(VideoLinkParser.needsRedirect("https://www.instagram.com/share/reel/BAabc123/"))
        assertTrue(VideoLinkParser.needsRedirect("https://vm.tiktok.com/ZMabc/"))
        assertFalse(VideoLinkParser.needsRedirect("https://www.instagram.com/reel/ABC/"))
    }
}
