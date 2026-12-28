package moe.ouom.neriplayer.platform.comments.mapper

import moe.ouom.neriplayer.data.model.comments.CommentError
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.platform.comments.CommentApiException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 酷狗评论解析测试，样本字段来自 rank/newest、rank/topliked 与 getReplyWithLike 的实际响应。 */
class KugouCommentMapperTest {

    @Test
    fun `rank page parses likes images level and preview replies`() {
        val root = JSONObject(
            """{"err_code":0,"count":715026,"current_page":1,"list":[
              {"id":315129160,"content":"虽然叫晴天，但整个故事都在下雨","user_name":"斯蒂芬梅西",
               "user_pic":"http://imge.kugou.com/kugouicon/165/a.jpg","user_id":766146941,
               "like":{"haslike":false,"count":122612,"likenum":122612},
               "reply_num":2198,"score":1198445184,"addtime":"2018-06-09 08:18:42",
               "images":[{"url":"https://cmtimgbssdl.kugou.com/x.jpg","width":1040,"height":1386}],
               "uinfo":[{"v":"LV.7"}],"puser":"","pcontent":"","is_reply":0,
               "replys":[{"id":111,"content":"神评","user_name":"Jay","user_id":222,
                 "like":{"likenum":3,"count":3},"is_reply":0,"score":1591362498,
                 "user_pic":"http://imge.kugou.com/kugouicon/165/b.jpg"}]},
              {"id":1284101089,"content":"没有图","user_name":"某人","like":{"likenum":0},"reply_num":0,
               "score":0,"addtime":"2026-12-28 15:53:12","images":"","is_reply":0}
            ]}"""
        )
        val page = parseKugouCommentPage(root, page = 1, pageSize = 20)
        assertEquals(715026L, page.total)
        assertTrue(page.hasMore)
        assertEquals(2, page.comments.size)
        val first = page.comments[0]
        assertEquals(CommentPlatform.KUGOU, first.platform)
        assertEquals("315129160", first.id)
        assertEquals("虽然叫晴天，但整个故事都在下雨", first.content)
        assertEquals("斯蒂芬梅西", first.username)
        assertEquals("https://imge.kugou.com/kugouicon/165/a.jpg", first.avatarUrl)
        assertEquals(122612L, first.likeCount)
        assertEquals(2198L, first.replyCount)
        assertEquals(1_198_445_184_000L, first.createTime)
        assertEquals(7, first.userLevel)
        assertEquals(1, first.images.size)
        assertEquals(1040, first.images[0].width)
        assertEquals(1, first.previewReplies.size)
        assertEquals("111", first.previewReplies[0].id)
        assertEquals("315129160", first.previewReplies[0].rootId)
        val second = page.comments[1]
        assertTrue(second.images.isEmpty())
        assertNull(second.userLevel)
        // score 缺失时用 addtime（北京时间）兜底
        assertEquals(1_798_444_392_000L, second.createTime)
    }

    @Test
    fun `reply page uses comments_num total and quote fields`() {
        val root = JSONObject(
            """{"err_code":0,"comments_num":2198,"current_page":1,"tid":"315129160","list":[
              {"id":778852353,"content":"反方向的钟算吗","is_reply":1,"tid":"315129160",
               "puser":"晨霜攀黛瓦","pcontent":"晴天、搁浅、安静","user_name":"无题密令",
               "user_id":2606368174,"like":{"likenum":0},"score":1794832707,
               "user_pic":"http://imge.kugou.com/kugouicon/165/c.jpg","images":""}
            ]}"""
        )
        val page = parseKugouReplyPage(root, rootId = "315129160", page = 1, pageSize = 20)
        assertEquals(2198L, page.total)
        assertTrue(page.hasMore)
        val reply = page.comments.single()
        assertEquals("无题密令", reply.username)
        assertEquals("315129160", reply.rootId)
        assertNull(reply.replyCount)
        assertEquals("晨霜攀黛瓦", reply.quotedComments.single().username)
        assertEquals("晴天、搁浅、安静", reply.quotedComments.single().content)
    }

    @Test
    fun `business error code maps to not found`() {
        val error = assertThrows(CommentApiException::class.java) {
            parseKugouCommentPage(JSONObject("""{"err_code":60102,"list":[]}"""), page = 1, pageSize = 20)
        }
        assertEquals(CommentError.NOT_FOUND, error.reason)
        assertFalse(error.code == 0)
    }
}
