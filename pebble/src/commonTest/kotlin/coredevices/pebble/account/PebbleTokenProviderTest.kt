package coredevices.pebble.account

import coredevices.firestore.PebbleUser
import coredevices.firestore.User
import coredevices.firestore.UsersDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PebbleTokenProviderTest {
    private class FakeUsersDao(override val user: Flow<PebbleUser?>) : UsersDao {
        override val loginEvents: Flow<PebbleUser> = emptyFlow()
        override suspend fun updateTodoBlockId(todoBlockId: String) {}
        override suspend fun initUserDevToken(rebbleUserToken: String?) {}
        override suspend fun updateLastConnectedWatch(serial: String) {}
        override suspend fun updateRingLifetimeCollectionCount(serial: String, count: Int) {}
        override fun init() {}
    }

    private class FakePebbleAccount(devToken: String?) : PebbleAccount {
        override val loggedIn = MutableStateFlow<String?>(null)
        override val devToken = MutableStateFlow(devToken)
        override suspend fun setToken(token: String?, bootUrl: String?) {}
        override suspend fun setDevPortalId() {}
    }

    private val neverSignedIn = MutableSharedFlow<PebbleUser?>()

    @Test
    fun usesTheSignedInUsersToken() = runTest {
        val user = PebbleUser(isAnonymousUser = false, user = User(rebbleUserToken = "rebble"))
        val provider = PebbleTokenProvider(FakeUsersDao(flowOf(user)), FakePebbleAccount("account"))
        assertEquals("rebble", provider.getDevToken())
    }

    @Test
    fun answersWithTheAccountTokenWhenNoSignInSettles() = runTest {
        val provider = PebbleTokenProvider(FakeUsersDao(neverSignedIn), FakePebbleAccount("account"))
        assertEquals("account", provider.getDevToken())
    }

    @Test
    fun answersWithNothingWhenThereIsNoAccountAtAll() = runTest {
        val provider = PebbleTokenProvider(FakeUsersDao(neverSignedIn), FakePebbleAccount(null))
        assertNull(provider.getDevToken())
    }
}
