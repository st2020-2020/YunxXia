package app.yunxia.feature.browser

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.yunxia.core.data.Account
import app.yunxia.core.data.AccountRepository
import app.yunxia.core.data.BucketRepository
import app.yunxia.core.data.BucketSummary
import app.yunxia.core.data.Favorite
import app.yunxia.core.data.Location
import app.yunxia.core.data.UiError
import app.yunxia.core.designsystem.format.regionDisplayName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BucketSort(val label: String) { Name("按名称"), Size("按存储量") }

data class RegionGroup(val region: String, val title: String, val buckets: List<BucketSummary>)

/** Client-side search over bucket names (case-insensitive substring). */
fun filterBuckets(buckets: List<BucketSummary>, query: String): List<BucketSummary> {
    val q = query.trim()
    return if (q.isEmpty()) buckets else buckets.filter { it.ref.name.contains(q, ignoreCase = true) }
}

fun filterFavorites(favorites: List<Favorite>, query: String): List<Favorite> {
    val q = query.trim()
    if (q.isEmpty()) return favorites
    return favorites.filter { it.label.contains(q, ignoreCase = true) || it.location.bucket.name.contains(q, ignoreCase = true) }
}

/** Groups by region (sorted by the Chinese display name), buckets sorted inside each group. */
fun groupBuckets(buckets: List<BucketSummary>, sort: BucketSort): List<RegionGroup> =
    buckets.groupBy { it.ref.region }
        .map { (region, list) ->
            val sorted = when (sort) {
                BucketSort.Name -> list.sortedBy { it.ref.name.lowercase() }
                BucketSort.Size -> list.sortedWith(compareByDescending<BucketSummary> { it.stat?.storageBytes ?: -1L }.thenBy { it.ref.name.lowercase() })
            }
            RegionGroup(region, regionDisplayName(region), sorted)
        }
        .sortedBy { it.title }

data class BucketsUiState(
    val accounts: List<Account> = emptyList(),
    val current: Account? = null,
    val loading: Boolean = true,
    val error: UiError? = null,
    val totalBuckets: Int = 0,
    val spaces: List<BucketSummary> = emptyList(),
    val shortcuts: List<Favorite> = emptyList(),
    val groups: List<RegionGroup> = emptyList(),
    val matchedBuckets: Int = 0,
    val favorites: List<Favorite> = emptyList(),
    val query: String = "",
    val searching: Boolean = false,
    val sort: BucketSort = BucketSort.Name,
    val editingFavorites: Boolean = false,
    val accountSheetOpen: Boolean = false,
)

class BucketsViewModel(
    private val accounts: AccountRepository,
    private val buckets: BucketRepository,
) : ViewModel() {

    private data class Local(
        val query: String = "",
        val searching: Boolean = false,
        val sort: BucketSort = BucketSort.Name,
        val editing: Boolean = false,
        val sheet: Boolean = false,
    )

    private val local = MutableStateFlow(Local())

    private val data = combine(accounts.accounts, accounts.current, buckets.buckets, buckets.favorites) { all, cur, b, fav ->
        listOf(all, cur, b, fav)
    }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<BucketsUiState> = combine(data, buckets.loading, buckets.error, local) { d, loading, error, l ->
        val all = d[2] as List<BucketSummary>
        val matched = filterBuckets(all, l.query)
        BucketsUiState(
            accounts = d[0] as List<Account>,
            current = d[1] as Account?,
            loading = loading,
            error = error,
            totalBuckets = all.size,
            spaces = all,
            shortcuts = d[3] as List<Favorite>,
            groups = groupBuckets(matched, l.sort),
            matchedBuckets = matched.size,
            favorites = filterFavorites((d[3] as List<Favorite>).filter { it.fileKey == null }, l.query),
            query = l.query,
            searching = l.searching,
            sort = l.sort,
            editingFavorites = l.editing,
            accountSheetOpen = l.sheet,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BucketsUiState())

    // The repository restores and refreshes once per account session. Only explicit refreshes start here.
    fun refresh() {
        viewModelScope.launch {
            try { buckets.refresh() } catch (e: CancellationException) { throw e } catch (_: Exception) {
                // The repository publishes the failure through `error`.
            }
        }
    }

    fun setQuery(q: String) = local.update { it.copy(query = q) }
    fun setSearching(on: Boolean) = local.update { if (on) it.copy(searching = true) else it.copy(searching = false, query = "") }
    fun setSort(sort: BucketSort) = local.update { it.copy(sort = sort) }
    fun toggleEditing() = local.update { it.copy(editing = !it.editing) }
    fun setAccountSheet(open: Boolean) = local.update { it.copy(sheet = open) }

    fun removeFavorite(location: Location) {
        viewModelScope.launch {
            try { buckets.removeFavorite(location) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
    }

    fun switchAccount(id: String) {
        local.update { it.copy(sheet = false) }
        if (accounts.current.value?.id == id) return
        viewModelScope.launch {
            try { accounts.switchTo(id) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
    }
}
