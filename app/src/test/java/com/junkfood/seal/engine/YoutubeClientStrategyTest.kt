package com.junkfood.seal.engine

import com.junkfood.seal.download.engine.subtitle.model.SubtitleFailure
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClient
import com.junkfood.seal.download.engine.subtitle.youtube.YoutubeClientStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeClientStrategyTest {

    @Test
    fun testDefaultClientChain() {
        val chain = YoutubeClientStrategy.getClientChainForAttempt(1)
        assertTrue(chain.contains(YoutubeClient.DEFAULT))
        assertTrue(chain.contains(YoutubeClient.EXCLUDE_WEB))
        assertFalse(chain.contains(YoutubeClient.WEB))
        val args = YoutubeClientStrategy.buildExtractorArgs(clientChain = chain)
        assertEquals("youtube:player_client=default,-web", args)
    }

    @Test
    fun testClientRotationOn403() {
        val nextChain = YoutubeClientStrategy.getNextStrategyForFailure(
            currentAttempt = 1,
            failure = SubtitleFailure.Http403()
        )
        assertNotNull(nextChain)
        assertFalse(nextChain!!.contains(YoutubeClient.WEB))
        assertTrue(nextChain.contains(YoutubeClient.EXCLUDE_WEB))
        assertTrue(nextChain.contains(YoutubeClient.TV_SAMSUNG))
    }

    @Test
    fun testClientRotationOnPoToken() {
        val nextChain = YoutubeClientStrategy.getNextStrategyForFailure(
            currentAttempt = 1,
            failure = SubtitleFailure.PoTokenRequired("test_vid")
        )
        assertNotNull(nextChain)
        assertFalse(nextChain!!.contains(YoutubeClient.WEB))
        assertTrue(nextChain.contains(YoutubeClient.EXCLUDE_WEB))
        assertTrue(nextChain.contains(YoutubeClient.VISIONOS))
    }

    @Test
    fun testClientRotationOnPrivateVideo() {
        val nextChain = YoutubeClientStrategy.getNextStrategyForFailure(
            currentAttempt = 1,
            failure = SubtitleFailure.PrivateVideo
        )
        assertNotNull(nextChain)
        assertFalse(nextChain!!.contains(YoutubeClient.WEB))
        assertTrue(nextChain.contains(YoutubeClient.EXCLUDE_WEB))
        assertTrue(nextChain.contains(YoutubeClient.WEB_EMBEDDED))
        assertTrue(nextChain.contains(YoutubeClient.TV_DOWNGRADED))
    }

    @Test
    fun testSkipTranslatedSubsArg() {
        val chain = listOf(YoutubeClient.DEFAULT, YoutubeClient.EXCLUDE_WEB)
        val argsWithSkip = YoutubeClientStrategy.buildExtractorArgs(
            clientChain = chain,
            skipTranslatedSubs = true
        )
        assertEquals("youtube:player_client=default,-web;skip=translated_subs", argsWithSkip)

        val argsWithoutSkip = YoutubeClientStrategy.buildExtractorArgs(
            clientChain = chain,
            skipTranslatedSubs = false
        )
        assertEquals("youtube:player_client=default,-web", argsWithoutSkip)
    }
}
