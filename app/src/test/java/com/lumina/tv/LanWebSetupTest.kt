package com.lumina.tv

import com.lumina.tv.lan.LanWebSetupServer
import org.junit.Assert.assertEquals
import org.junit.Test

class LanWebSetupTest {
    @Test
    fun parsesJsonPayload() {
        val body = """{"serverUrl":"http://192.168.1.97:8096","username":"admin","password":"pw"}"""
        val p = LanWebSetupServer.parseLoginPayload(body, "application/json")
        assertEquals("http://192.168.1.97:8096", p.serverUrl)
        assertEquals("admin", p.username)
        assertEquals("pw", p.password)
    }

    @Test
    fun parsesFormEncodedPayload() {
        val body = "serverUrl=http%3A%2F%2F192.168.1.97%3A8096&username=admin&password=pw"
        val p = LanWebSetupServer.parseLoginPayload(body, "application/x-www-form-urlencoded")
        assertEquals("http://192.168.1.97:8096", p.serverUrl)
        assertEquals("admin", p.username)
        assertEquals("pw", p.password)
    }
}
