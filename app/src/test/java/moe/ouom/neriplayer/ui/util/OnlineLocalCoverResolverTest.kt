package moe.ouom.neriplayer.ui.util

import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineLocalCoverResolverTest {
    @Test
    fun `exact title artist duration scores above threshold`() {
        val score = OnlineLocalCoverResolver.scoreCandidate(
            songName = "吻别", songArtist = "张学友", songDurationMs = 300_000,
            candidateTitle = "吻别", candidateArtist = "张学友", candidateDurationMs = 301_000
        )
        assertTrue(score >= 70)
    }

    @Test
    fun `placeholder artist still matches on exact title`() {
        val score = OnlineLocalCoverResolver.scoreCandidate(
            songName = "渡口", songArtist = "未知歌手", songDurationMs = 240_000,
            candidateTitle = "渡口", candidateArtist = "蔡琴", candidateDurationMs = 241_000
        )
        assertTrue(score >= 70)
    }

    @Test
    fun `different song scores zero`() {
        val score = OnlineLocalCoverResolver.scoreCandidate(
            songName = "吻别", songArtist = "张学友", songDurationMs = 300_000,
            candidateTitle = "千千阙歌", candidateArtist = "陈慧娴", candidateDurationMs = 300_000
        )
        assertTrue(score < 70)
    }
}
