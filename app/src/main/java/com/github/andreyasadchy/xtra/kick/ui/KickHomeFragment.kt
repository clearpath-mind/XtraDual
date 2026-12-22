package com.github.andreyasadchy.xtra.kick.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.Fragment
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/**
 * Kick-mode home inside MainActivity's NavHost (kick_nav_graph).
 * Hosts the same KickHomeScreen previously shown by the standalone
 * KickActivity, with an auth-refresh tick so login state/follows re-read
 * on resume.
 */
class KickHomeFragment : Fragment() {
    private var authRefresh by mutableStateOf(0)

    override fun onResume() {
        super.onResume()
        authRefresh++
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        return ComposeView(requireContext()).apply {
            setViewTreeLifecycleOwner(viewLifecycleOwner)
            setViewTreeSavedStateRegistryOwner(viewLifecycleOwner)
            setContent {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        KickHomeScreen(
                            authRefresh = authRefresh,
                            onLoginClick = {
                                startActivity(Intent(requireContext(), KickLoginActivity::class.java))
                            },
                        )
                    }
                }
            }
        }
    }
}
