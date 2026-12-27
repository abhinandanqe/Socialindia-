package com.example

import android.app.Application
import android.os.Bundle
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import com.example.ui.LiveEngineBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LiveEngineBindingTest {
    // Mirrors the prebuilt fragment's engine lifetime, without a native camera or live credentials.
    class Preview : Fragment() {
        val events = mutableListOf<String>()
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            events += "init"
        }
        override fun onDestroy() {
            events += "destroy"
            super.onDestroy()
        }
    }

    private fun exercise(block: (Preview, () -> Unit) -> Unit) {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val preview = Preview()
        try {
            block(preview) {
                controller.get().supportFragmentManager.beginTransaction().add(preview, "preview").commitNow()
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun coldStartRegistersAfterInitAndDetachesBeforeEngineDestruction() {
        lateinit var preview: Preview
        lateinit var binding: LiveEngineBinding
        exercise { p, mount ->
            preview = p
            binding = LiveEngineBinding(p.lifecycle, { p.events += "add" }, { p.events += "remove" }, { error("failed") })
            binding.bind()
            assertTrue(p.events.isEmpty())
            mount()
            binding.bind()
            assertEquals(listOf("init", "add"), p.events)
        }
        binding.close()
        assertEquals(listOf("init", "add", "remove", "destroy"), preview.events)
    }

    @Test fun failedRegistrationDoesNotCallRemove() = exercise { p, mount ->
        val binding = LiveEngineBinding(p.lifecycle, {
            p.events += "add"
            throw NullPointerException("no dispatcher")
        }, { error("must not remove after failed add") }, { p.events += "retry" })
        binding.bind()
        mount()
        binding.close()
        assertEquals(listOf("init", "add", "retry"), p.events)
    }

    @Test fun cleanupSurvivesLostDispatcherAndOnlyTriesOnce() = exercise { p, mount ->
        val binding = LiveEngineBinding(p.lifecycle, { p.events += "add" }, {
            p.events += "remove"
            throw NullPointerException("dispatcher destroyed")
        }, { error("failed") })
        binding.bind()
        mount()
        binding.close()
        binding.close()
        assertEquals(listOf("init", "add", "remove"), p.events)
    }

    @Test fun exitBeforeQueuedMountDoesNotRegister() = exercise { p, mount ->
        val binding = LiveEngineBinding(p.lifecycle, { error("late add") }, { error("late remove") }, { error("failed") })
        binding.bind()
        binding.close()
        mount()
        assertEquals(listOf("init"), p.events)
    }

    @Test fun synchronousExitDuringRegistrationDoesNotLeakListener() = exercise { p, mount ->
        lateinit var binding: LiveEngineBinding
        binding = LiveEngineBinding(p.lifecycle, {
            p.events += "add"
            binding.close()
        }, { p.events += "remove" }, { error("failed") })
        binding.bind()
        mount()
        assertEquals(listOf("init", "add", "remove"), p.events)
    }
}
