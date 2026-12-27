package cn.xstudy.ime

import android.content.pm.PackageManager
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Supplementary archive parse. This does not claim a successful OS installation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class ArchiveTest {
    @Test fun signedPackage(){
        val apk=File("../dist/ZhiTi-1.0.apk")
        assumeTrue("Generate signed APK first",apk.isFile)
        val pm=RuntimeEnvironment.getApplication().packageManager
        val flags=PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
            PackageManager.GET_META_DATA or PackageManager.GET_PERMISSIONS
        val info=requireNotNull(pm.getPackageArchiveInfo(apk.absolutePath,flags))
        assertEquals("cn.xstudy.ime",info.packageName)
        assertEquals(35,info.applicationInfo!!.targetSdkVersion)
        assertEquals("cn.xstudy.ime.MainActivity",info.activities!!.single().name)
        val service=info.services!!.single()
        assertEquals("cn.xstudy.ime.Keyboard",service.name)
        assertTrue(service.exported)
        assertEquals("android.permission.BIND_INPUT_METHOD",service.permission)
        assertTrue(service.metaData.containsKey("android.view.im"))
        assertTrue(info.requestedPermissions.orEmpty().contains("android.permission.INTERNET"))
    }
}
