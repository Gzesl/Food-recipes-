package com.example

import com.example.domain.FrameScore
import com.example.domain.QuantityParser
import com.example.domain.SocialLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MediaAndLinksUnitTest {

    @Test
    fun instagramLinksBecomeCanonical() {
        assertEquals(
            "https://www.instagram.com/reel/C9xYz_12-a/",
            SocialLinks.normalize("https://www.instagram.com/reel/C9xYz_12-a/?igsh=MWZ0bGx4&utm_source=ig_web")
        )
        assertEquals(
            "https://www.instagram.com/reel/AbC123/",
            SocialLinks.normalize("https://instagram.com/reels/AbC123")
        )
        assertEquals(
            "https://www.instagram.com/p/XyZ789/",
            SocialLinks.normalize("https://www.instagram.com/chef.name/p/XyZ789/?img_index=1")
        )
        assertEquals("AbC123", SocialLinks.instagramCode("https://www.instagram.com/tv/AbC123/"))
        assertEquals(
            "https://www.instagram.com/reel/AbC123/embed/captioned/",
            SocialLinks.instagramEmbedUrl("https://www.instagram.com/reels/AbC123/?x=1")
        )
    }

    @Test
    fun tiktokLinksBecomeCanonical() {
        assertEquals(
            "https://www.tiktok.com/@chef_ali/video/7312345678901234567",
            SocialLinks.normalize("https://www.tiktok.com/@chef_ali/video/7312345678901234567?is_from_webapp=1&sender_device=pc")
        )
        assertEquals("7312345678901234567", SocialLinks.tiktokVideoId("https://m.tiktok.com/v/7312345678901234567.html"))
        assertTrue(SocialLinks.isTikTokShortLink("https://vm.tiktok.com/ZMabc123/"))
        assertTrue(SocialLinks.isTikTokShortLink("https://www.tiktok.com/t/ZT8abc/"))
        assertFalse(SocialLinks.isTikTokShortLink("https://www.tiktok.com/@a/video/1"))
        assertEquals("https://vm.tiktok.com/ZMabc123/", SocialLinks.normalize("https://vm.tiktok.com/ZMabc123/?k=1"))
    }

    @Test
    fun firstUrlDropsSharePunctuation() {
        val shared = "شوف هالوصفة: https://www.instagram.com/reel/AbC123/?igsh=xyz، رهيبة!"
        assertEquals("https://www.instagram.com/reel/AbC123/?igsh=xyz", SocialLinks.firstUrl(shared))
        assertNull(SocialLinks.firstUrl("بدون رابط"))
    }

    @Test
    fun instagramPreviewCaptionAndGenericText() {
        val preview = "1,234 likes, 56 comments - chef.name on March 3, 2024: \"كبسة دجاج سهلة: رز، دجاج، بهارات\""
        assertEquals("كبسة دجاج سهلة: رز، دجاج، بهارات", SocialLinks.instagramCaptionFromPreview(preview))
        assertTrue(SocialLinks.isGenericText("Instagram"))
        assertTrue(SocialLinks.isGenericText("Login • Instagram"))
        assertTrue(SocialLinks.isGenericText("TikTok - Make Your Day"))
        assertFalse(SocialLinks.isGenericText("كبسة دجاج سهلة بالخطوات والمقادير"))
    }

    @Test
    fun quantityParserReadsArabicDigitsAndFractions() {
        assertEquals(2.5, QuantityParser.parse("٢٫٥")!!, 1e-9)
        assertEquals(0.5, QuantityParser.parse("1/2")!!, 1e-9)
        assertEquals(0.5, QuantityParser.parse("١/٢")!!, 1e-9)
        assertEquals(1.5, QuantityParser.parse("1 1/2")!!, 1e-9)
        assertEquals(1.5, QuantityParser.parse("1½")!!, 1e-9)
        assertEquals(0.75, QuantityParser.parse("¾")!!, 1e-9)
        assertEquals(3.0, QuantityParser.parse(" 3 ")!!, 1e-9)
        assertEquals(2.25, QuantityParser.parse("2,25")!!, 1e-9)
        assertNull(QuantityParser.parse(""))
        assertNull(QuantityParser.parse("abc"))
        assertNull(QuantityParser.parse("1/0"))
    }

    @Test
    fun foodLikeFramesBeatTalkingHeads() {
        val side = 32
        val random = Random(7)
        // Colourful, detailed plate: reds, greens and yellows with texture.
        val palette = intArrayOf(0xD23C1E, 0x3C9A3A, 0xF2C230, 0xFFFFFF, 0x7A3B12)
        val food = IntArray(side * side) { 0xFF000000.toInt() or palette[random.nextInt(palette.size)] }
        // Flat skin tone with a plain background, like a person facing the camera.
        val face = IntArray(side * side) { i ->
            val x = i % side
            if (x in 6..25) 0xFFE0AC90.toInt() else 0xFF8A8A8A.toInt()
        }
        val foodScore = FrameScore.score(food, faceFraction = 0f, position = 0.7f)
        val faceScore = FrameScore.score(face, faceFraction = 0.6f, position = 0.05f)
        assertTrue("food $foodScore should beat face $faceScore", foodScore > faceScore)
        assertEquals(1, FrameScore.bestIndex(listOf(faceScore, foodScore)))
        assertEquals(-1, FrameScore.bestIndex(emptyList()))
        assertTrue(FrameScore.isSkin(0xE0, 0xAC, 0x90))
        assertFalse(FrameScore.isSkin(0x3C, 0x9A, 0x3A))
    }

    @Test
    fun darkFramesScoreLow() {
        val dark = IntArray(16 * 16) { 0xFF050505.toInt() }
        val normal = IntArray(16 * 16) { i -> if (i % 2 == 0) 0xFFC8501E.toInt() else 0xFF2E8B57.toInt() }
        assertTrue(FrameScore.score(normal) > FrameScore.score(dark))
    }
}
