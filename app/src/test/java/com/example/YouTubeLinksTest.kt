package com.example

import com.example.domain.SocialLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeLinksTest {

    private val watch = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"

    @Test
    fun everyShapeBecomesTheWatchLink() {
        listOf(
            "http://youtube.com/watch?v=dQw4w9WgXcQ",
            "https://m.youtube.com/watch?feature=share&v=dQw4w9WgXcQ&t=30s",
            "https://youtu.be/dQw4w9WgXcQ?si=abc123",
            "http://youtu.be/dQw4w9WgXcQ.",
            "https://www.youtube.com/shorts/dQw4w9WgXcQ?feature=share",
            "https://youtube.com/live/dQw4w9WgXcQ",
            "https://www.youtube.com/embed/dQw4w9WgXcQ",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RD"
        ).forEach { assertEquals(it, watch, SocialLinks.normalize(it)) }
    }

    @Test
    fun recognisesYouTubeAndLeavesOthersAlone() {
        assertTrue(SocialLinks.isYouTube("https://youtu.be/dQw4w9WgXcQ"))
        assertNull(SocialLinks.youtubeVideoId("https://www.youtube.com/@somechannel"))
        assertEquals("https://example.com/recipe", SocialLinks.normalize("https://example.com/recipe"))
    }

    @Test
    fun firstUrlInSharedText() {
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ?si=x",
            SocialLinks.firstUrl("شوفوا الطبخة https://youtu.be/dQw4w9WgXcQ?si=x!")
        )
    }
}
