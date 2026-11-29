package com.example

import com.example.data.model.PostFormat
import com.example.data.repository.OmniRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OmniRepositoryTest {

    private lateinit var repository: OmniRepository

    @Before
    fun setUp() {
        repository = OmniRepository()
    }

    @Test
    fun testInitialFeedIsEmpty() {
        assertTrue("Demo posts must not be seeded", repository.postsFlow.value.isEmpty())
        assertTrue("Demo stories must not be seeded", repository.storiesFlow.value.isEmpty())
        assertTrue("Demo communities must not be seeded", repository.getCommunities().isEmpty())
    }

    @Test
    fun testToggleLikeOnUserCreatedPost() {
        val post = repository.createPost(
            format = PostFormat.CHATTER,
            title = null,
            body = "A real user-created post",
            mediaUrls = emptyList(),
            community = null,
            tags = emptyList()
        )
        repository.toggleLike(post.id)
        val updated = repository.postsFlow.value.first { it.id == post.id }
        assertTrue(updated.isLiked)
        assertEquals(1, updated.likeCount)
    }

    @Test
    fun testCastVoteOnUserCreatedForumPost() {
        val post = repository.createPost(
            format = PostFormat.FORUM,
            title = "Discussion",
            body = "A real user-created forum post",
            mediaUrls = emptyList(),
            community = null,
            tags = emptyList()
        )
        repository.castVote(post.id, 1)
        val updated = repository.postsFlow.value.first { it.id == post.id }
        assertEquals(1, updated.userVote)
        assertEquals(1, updated.upvoteCount)
    }

    @Test
    fun testCreatePost() {
        val initialSize = repository.postsFlow.value.size
        val newPost = repository.createPost(
            format = PostFormat.CHATTER,
            title = null,
            body = "Testing a user-created post",
            mediaUrls = emptyList(),
            community = null,
            tags = listOf("Test")
        )
        assertNotNull(newPost)
        assertEquals(initialSize + 1, repository.postsFlow.value.size)
        assertEquals("Testing a user-created post", repository.postsFlow.value.first().body)
    }

    @Test
    fun testOmniViewModelHasApplicationConstructor() {
        val constructor = com.example.ui.viewmodel.OmniViewModel::class.java
            .getConstructor(android.app.Application::class.java)
        assertNotNull("OmniViewModel must have a public (Application) constructor for ViewModelProvider", constructor)
    }
}
