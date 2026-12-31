package io.legado.app.ui.book.search

import android.app.Application
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import io.legado.app.data.AppDatabase
import io.legado.app.data.entities.SearchBook
import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import io.legado.app.ui.design.theme.NgAppTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import splitties.init.appCtx

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w375dp-h812dp-xhdpi", application = InterfaceFontTestApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchSortScrollTest {

    @get:Rule
    val compose = createComposeRule()

    private val delegate by lazy {
        Class.forName("io.legado.app.data.AppDatabaseKt")
            .getDeclaredField("appDb\$delegate").apply { isAccessible = true }.get(null)
    }
    private val databaseField by lazy {
        delegate.javaClass.getDeclaredField("_value").apply { isAccessible = true }
    }
    private var database: AppDatabase? = null
    private var previousDatabase: Any? = null

    @After
    fun tearDown() {
        database?.let { db ->
            databaseField.set(delegate, previousDatabase)
            db.close()
        }
        database = null
    }

    private fun installDatabase() {
        if (database == null) {
            previousDatabase = databaseField.get(delegate)
            val db = Room.inMemoryDatabaseBuilder(appCtx as Application, AppDatabase::class.java)
                .allowMainThreadQueries().build()
            databaseField.set(delegate, db)
            database = db
        }
    }

    @Test
    fun finishScrollDecisionOnlyForFreshSearchWithWordSort() {
        assertTrue(shouldScrollToTopOnFinish(sortByWordCount = true, pagingMore = false))
        assertFalse(shouldScrollToTopOnFinish(sortByWordCount = true, pagingMore = true))
        assertFalse(shouldScrollToTopOnFinish(sortByWordCount = false, pagingMore = false))
        assertFalse(shouldScrollToTopOnFinish(sortByWordCount = false, pagingMore = true))
    }

    @Test
    fun toggleSortByWordCountIncrementsScrollToTopToken() {
        installDatabase()
        val viewModel = SearchViewModel(appCtx as Application)
        val startToken = viewModel.uiState.value.scrollToTopToken
        assertFalse(viewModel.uiState.value.sortByWordCount)

        viewModel.toggleSortByWordCount()
        assertTrue(viewModel.uiState.value.sortByWordCount)
        assertEquals(startToken + 1, viewModel.uiState.value.scrollToTopToken)

        viewModel.toggleSortByWordCount()
        assertFalse(viewModel.uiState.value.sortByWordCount)
        assertEquals(startToken + 2, viewModel.uiState.value.scrollToTopToken)
    }

    @Test
    fun searchResultListReturnsToPageOneWhenScrollToTopTokenAdvances() {
        val booksState = mutableStateOf(
            (0 until 40).map { index -> book(index, "${10 * index}字") }
        )
        val tokenState = mutableStateOf(0L)
        val listState = LazyListState()

        compose.setContent {
            NgAppTheme(updateSystemBars = false) {
                SearchResultList(
                    books = booksState.value,
                    isSearching = false,
                    hasMore = false,
                    manualStopped = false,
                    resultRevision = booksState.value.size.toLong(),
                    scrollToTopToken = tokenState.value,
                    bookshelfRevision = 0L,
                    onBookClick = {},
                    onBookLongClick = {},
                    isInBookshelf = { false },
                    onLoadMore = {},
                    listState = listState,
                )
            }
        }

        val anchorName = booksState.value[20].name
        runBlocking { listState.scrollToItem(20) }
        compose.waitForIdle()
        compose.onNodeWithText(anchorName, useUnmergedTree = true).assertIsDisplayed()
        assertTrue(
            compose.onAllNodesWithText(booksState.value[0].name, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        val reordered = SearchResultOrdering.sortByWordCountDescending(
            (0 until 40).map { index -> book(index, "${(index + 1) * 500}字") }
        )
        compose.runOnIdle {
            booksState.value = reordered
        }
        compose.waitForIdle()
        compose.onNodeWithText(anchorName, useUnmergedTree = true).assertIsDisplayed()
        assertTrue(
            compose.onAllNodesWithText(reordered.first().name, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        compose.runOnIdle {
            tokenState.value = 1L
        }
        compose.waitForIdle()
        compose.onNodeWithText(reordered.first().name, useUnmergedTree = true).assertIsDisplayed()
        assertTrue(
            compose.onAllNodesWithText(anchorName, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }

    private fun book(index: Int, wordCount: String) = SearchBook(
        bookUrl = "https://search-sort.invalid/book/$index",
        origin = "https://search-sort.invalid",
        name = "排序测试书-$index",
        author = "作者$index",
        wordCount = wordCount,
    )
}
