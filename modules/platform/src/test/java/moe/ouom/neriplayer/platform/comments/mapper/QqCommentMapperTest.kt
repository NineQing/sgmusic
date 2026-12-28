package moe.ouom.neriplayer.platform.comments.mapper

import moe.ouom.neriplayer.data.model.comments.CommentError
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.platform.comments.CommentApiException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** QQ 音乐评论解析测试，样本字段来自 `fcg_global_comment_h5.fcg` 的实际响应。 */
class QqCommentMapperTest {

    @Test
    fun `hot page parses root comment preview replies and emotes`() {
        val root = JSONObject(
            """{"code":0,"subcode":0,"comment":{"commenttotal":557,"commentlist":[
              {"commentid":"1!abc","rootcommentid":"1!abc","rootcommentcontent":"[em]e400136[/em]好听",
               "rootcommentnick":"@张三","nick":"张三","avatarurl":"http://thirdqq.qlogo.cn/g?b=sdk&k=4HWCGXdt&s=140",
               "praisenum":12,"time":1490326280,"uin":"12345","ispraise":0,
               "middlecommentcontent":[
                 {"subcommentid":"1!r1","subcommentcontent":"确实","replynick":"@李四","replyednick":"@张三","replyuin":"222"}
               ]}
            ]}}"""
        )
        val page = parseQqCommentPage(root, page = 1, pageSize = 20)
        assertEquals(557L, page.total)
        assertTrue(page.hasMore)
        assertEquals(1, page.comments.size)
        val comment = page.comments[0]
        assertEquals(CommentPlatform.QQ, comment.platform)
        assertEquals("1!abc", comment.id)
        assertEquals("张三", comment.username)
        assertEquals("[em]e400136[/em]好听", comment.content)
        assertEquals("https://thirdqq.qlogo.cn/g?b=sdk&k=4HWCGXdt&s=140", comment.avatarUrl)
        assertEquals(12L, comment.likeCount)
        assertEquals(1_490_326_280_000L, comment.createTime)
        assertEquals(1L, comment.replyCount)
        assertEquals(1, comment.previewReplies.size)
        val reply = comment.previewReplies[0]
        assertEquals("1!r1", reply.id)
        assertEquals("李四", reply.username)
        assertEquals("确实", reply.content)
        assertEquals("1!abc", reply.rootId)
        assertEquals("张三", reply.quotedComments.single().username)
        val emote = comment.emotes.single()
        assertEquals("[em]e400136[/em]", emote.placeholder)
        assertTrue(emote.url.endsWith("/qzone/em/e400136.png"))
    }

    @Test
    fun `comment without replies has zero reply count and no preview`() {
        val root = JSONObject(
            """{"code":0,"subcode":0,"comment":{"commenttotal":1,"commentlist":[
              {"commentid":"1!x","rootcommentcontent":"只有这一条","nick":"路人","middlecommentcontent":null}
            ]}}"""
        )
        val page = parseQqCommentPage(root, page = 1, pageSize = 20)
        assertEquals(0L, page.comments[0].replyCount)
        assertTrue(page.comments[0].previewReplies.isEmpty())
        assertNull(page.comments[0].avatarUrl)
        assertFalse(page.hasMore)
    }

    @Test
    fun `allow comment zero maps to closed`() {
        val root = JSONObject("""{"code":0,"allow_comment":0,"comment":{"commenttotal":0,"commentlist":[]}}""")
        val error = assertThrows(CommentApiException::class.java) {
            parseQqCommentPage(root, page = 1, pageSize = 20)
        }
        assertEquals(CommentError.CLOSED, error.reason)
    }

    @Test
    fun `non zero code maps to error`() {
        val root = JSONObject("""{"code":1000,"subcode":1000}""")
        val error = assertThrows(CommentApiException::class.java) {
            parseQqCommentPage(root, page = 1, pageSize = 20)
        }
        assertEquals(CommentError.PERMISSION, error.reason)
        assertNotNull(error.message)
    }
}
