package moe.ouom.neriplayer.platform.comments.mapper

import moe.ouom.neriplayer.data.model.comments.CommentError
import moe.ouom.neriplayer.data.model.comments.CommentPlatform
import moe.ouom.neriplayer.data.model.comments.CommentSort
import moe.ouom.neriplayer.platform.comments.CommentApiException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 酷我评论解析测试，样本字段来自 get_comment / get_rec_comment 的实际响应。 */
class KuwoCommentMapperTest {

    @Test
    fun `newest page parses comments and child preview replies`() {
        val root = JSONObject(
            """{"code":"200","result":"ok","comments_counts":20,"comments":[
              {"id":"530134530","msg":"每一个调调都是青春","time":"1539786533","like_num":"43",
               "u_id":"421615750","u_name":"一夜繁华","u_pic":"http://img2.kuwo.cn/star/userhead/a.jpg",
               "is_like":"false","mpic":"http://img1.kuwo.cn/pic.jpg","be_replied_commentId":"",
               "child_comment_count":1,
               "child_comments":[
                 {"id":"736964254","msg":"[鄙视][微笑]","time":"1621853466","like_num":"0",
                  "u_id":"532855374","u_name":"D丢丢","u_pic":"http://thirdqq.qlogo.cn/b.jpg",
                  "be_replied_commentId":"530134530"}
               ]},
              {"id":"807933817","msg":"😖","time":"1637761789","like_num":"0",
               "u_id":"524151681","u_name":"地狱","u_pic":"","is_like":"false","mpic":""}
            ]}"""
        )
        val page = parseKuwoCommentPage(root, page = 1, pageSize = 20, sort = CommentSort.NEWEST)
        assertEquals(20L, page.total)
        assertTrue(page.hasMore)
        assertEquals(2, page.comments.size)
        val first = page.comments[0]
        assertEquals(CommentPlatform.KUWO, first.platform)
        assertEquals("530134530", first.id)
        assertEquals("一夜繁华", first.username)
        assertEquals("https://img2.kuwo.cn/star/userhead/a.jpg", first.avatarUrl)
        assertEquals(43L, first.likeCount)
        assertEquals(1_539_786_533_000L, first.createTime)
        assertEquals(1L, first.replyCount)
        assertEquals("https://img1.kuwo.cn/pic.jpg", first.images.single().url)
        val reply = first.previewReplies.single()
        assertEquals("736964254", reply.id)
        assertEquals("530134530", reply.rootId)
        assertEquals("一夜繁华", reply.quotedComments.single().username)
        val second = page.comments[1]
        assertNull(second.avatarUrl)
        assertTrue(second.images.isEmpty())
        assertNull(second.replyCount)
    }

    @Test
    fun `hot page reads hot_comments and does not paginate`() {
        val root = JSONObject(
            """{"code":"200","result":"ok","comments_counts":20,"hot_comments_counts":4,
                "comments":[],"hot_comments":[
              {"id":"1","msg":"热门第一条","time":"1500000000","like_num":"8","u_id":"1",
               "u_name":"甲","u_pic":"","is_like":"false"}
            ]}"""
        )
        val page = parseKuwoCommentPage(root, page = 1, pageSize = 20, sort = CommentSort.HOT)
        assertEquals(4L, page.total)
        assertFalse(page.hasMore)
        assertEquals("热门第一条", page.comments.single().content)
    }

    @Test
    fun `non 200 code maps to api error`() {
        val error = assertThrows(CommentApiException::class.java) {
            parseKuwoCommentPage(
                JSONObject("""{"code":"600","result":"ok","comments":[]}"""),
                page = 1,
                pageSize = 20,
                sort = CommentSort.NEWEST
            )
        }
        assertEquals(CommentError.API, error.reason)
        assertEquals(600, error.code)
    }
}
