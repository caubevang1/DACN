package vn.musicbox.ingestion.apify;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.json.JsonMapper;
import vn.musicbox.ingestion.apify.ApifyClient.Post;

/** Dataset items as returned by apify/facebook-posts-scraper. */
class ApifyParseTests {

    private final ApifyHttpClient client = ApifyHttpClient.forParsing(JsonMapper.builder().build());

    @Test
    void readsPostsAndSkipsBrokenItems() {
        List<Post> posts = client.parse("""
                [
                  {"facebookUrl": "https://www.facebook.com/musicboxmau", "postId": "1234567890",
                   "url": "https://www.facebook.com/musicboxmau/posts/pfbid02abc",
                   "time": "2026-12-08T12:30:00.000Z", "timestamp": 1796733000,
                   "text": "Bảng giá mới áp dụng từ 15/12", "likes": 12,
                   "media": [
                     {"__typename": "Photo", "thumbnail": "https://scontent.xx.fbcdn.net/t.jpg",
                      "photo_image": {"uri": "https://scontent.xx.fbcdn.net/full.jpg", "height": 1080}},
                     {"__typename": "Video", "thumbnail": "https://scontent.xx.fbcdn.net/v.jpg"}
                   ]},
                  {"postId": "222", "timestamp": 1796700000, "text": "Chỉ có giờ dạng số"},
                  {"url": "https://www.facebook.com/x/posts/3", "text": "Không có thời gian"},
                  {"error": "no_items", "errorDescription": "Empty or private data for provided input"}
                ]""");
        assertThat(posts).hasSize(2);
        Post first = posts.getFirst();
        assertThat(first.id()).isEqualTo("1234567890");
        assertThat(first.url()).isEqualTo("https://www.facebook.com/musicboxmau/posts/pfbid02abc");
        assertThat(first.postedAt().toInstant())
                .isEqualTo(OffsetDateTime.of(2026, 12, 8, 12, 30, 0, 0, ZoneOffset.UTC).toInstant());
        assertThat(first.imageUrls()).containsExactly("https://scontent.xx.fbcdn.net/full.jpg");
        assertThat(posts.get(1).postedAt().toEpochSecond()).isEqualTo(1796700000L);
        assertThat(posts.get(1).url()).isNull();
        assertThat(posts.get(1).imageUrls()).isEmpty();
    }

    @Test
    void readsThePageProfilePicture() {
        assertThat(client.avatar("""
                [{"title": "ZSpace", "pageUrl": "https://www.facebook.com/ZSpacevietnam",
                  "profilePictureUrl": "https://scontent.xx.fbcdn.net/v/t39/1.jpg?ctp=s200x200",
                  "coverPhotoUrl": "https://scontent.xx.fbcdn.net/v/t39/2.jpg"}]"""))
                .isEqualTo("https://scontent.xx.fbcdn.net/v/t39/1.jpg?ctp=s200x200");
        assertThat(client.avatar("[{\"title\": \"x\"}]")).isNull();
        assertThat(client.avatar("[{\"profilePictureUrl\": \"http://insecure/1.jpg\"}]")).isNull();
        assertThat(client.avatar(null)).isNull();
    }

    @Test
    void emptyOrOddAnswers() {
        assertThat(client.parse("[]")).isEmpty();
        assertThat(client.parse("{\"error\": \"x\"}")).isEmpty();
        assertThat(client.parse(null)).isEmpty();
        assertThat(client.configured()).isFalse();
    }

    @Test
    void unreadablePageIsReported() {
        assertThat(client.pageError("""
                [{"url": "https://www.facebook.com/share/18GX2BP5qo/", "error": "age_restricted",
                  "errorDescription": "This content is age-restricted."}]"""))
                .contains("age_restricted").contains("đăng nhập").doesNotContain("..");
        assertThat(client.pageError("""
                [{"url": "https://www.facebook.com/x", "error": "not_found"}]""")).contains("not_found")
                .contains("sửa quán");
        assertThat(client.pageError("""
                [{"error": "no_items", "errorDescription": "Empty or private data for provided input"}]""")).isNull();
        assertThat(client.pageError("[]")).isNull();
    }
}
