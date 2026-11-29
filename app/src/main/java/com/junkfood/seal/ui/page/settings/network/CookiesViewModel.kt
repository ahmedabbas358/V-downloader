package com.junkfood.seal.ui.page.settings.network

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.junkfood.seal.database.objects.CookieProfile
import com.junkfood.seal.util.DatabaseUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CookiesViewModel : ViewModel() {
    companion object {
        const val NEW_PROFILE_ID = 0
    }

    data class ViewState(
        val editingCookieProfile: CookieProfile =
            CookieProfile(id = NEW_PROFILE_ID, url = "", content = "")
    )

    val cookiesFlow = DatabaseUtil.getCookiesFlow()

    private val mutableStateFlow = MutableStateFlow(ViewState())
    val stateFlow = mutableStateFlow.asStateFlow()
    private val state
        get() = stateFlow.value

    fun setEditingProfile(
        cookieProfile: CookieProfile =
            CookieProfile(id = NEW_PROFILE_ID, url = "https://", content = "")
    ) {
        mutableStateFlow.update { it.copy(editingCookieProfile = cookieProfile) }
    }

    fun deleteCookieProfile(cookieProfile: CookieProfile = state.editingCookieProfile) {
        viewModelScope.launch(Dispatchers.IO) { DatabaseUtil.deleteCookieProfile(cookieProfile) }
    }

    fun generateNewCookies(content: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val newProfile = stateFlow.value.editingCookieProfile.copy(content = content)
            if (newProfile.id == NEW_PROFILE_ID) {
                DatabaseUtil.insertCookieProfile(newProfile)
                val inserted =
                    DatabaseUtil.getCookiesFlow().firstOrNull()?.lastOrNull {
                        it.url == newProfile.url && it.content == content
                    } ?: newProfile
                mutableStateFlow.update { it.copy(editingCookieProfile = inserted) }
            } else {
                DatabaseUtil.updateCookieProfile(newProfile)
                mutableStateFlow.update { it.copy(editingCookieProfile = newProfile) }
            }
        }
    }

    fun prepareProfileForUrl(url: String) {
        val targetUrl = url.trim().ifEmpty { "https://" }
        mutableStateFlow.update {
            it.copy(
                editingCookieProfile =
                    CookieProfile(id = NEW_PROFILE_ID, url = targetUrl, content = "")
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            val existing =
                DatabaseUtil.getCookiesFlow().firstOrNull()?.firstOrNull {
                    it.url.equals(targetUrl, ignoreCase = true)
                }
            if (existing != null) {
                mutableStateFlow.update { it.copy(editingCookieProfile = existing) }
            }
        }
    }

    fun updateUrl(url: String) {
        setEditingProfile(cookieProfile = state.editingCookieProfile.copy(url = url))
    }

    fun updateContent(content: String) =
        mutableStateFlow.update {
            it.copy(editingCookieProfile = it.editingCookieProfile.copy(content = content))
        }

    fun updateCookieProfile(profile: CookieProfile = state.editingCookieProfile) {
        viewModelScope.launch(Dispatchers.IO) {
            if (profile.id == NEW_PROFILE_ID) {
                DatabaseUtil.insertCookieProfile(profile)
            } else {
                DatabaseUtil.updateCookieProfile(profile)
            }
        }
    }
}
