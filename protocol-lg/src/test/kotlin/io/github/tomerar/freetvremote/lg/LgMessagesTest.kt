package io.github.tomerar.freetvremote.lg

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The SSAP messages, the manifest and the rules that read the TV's answers. */
class LgMessagesTest {
    private fun obj(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private fun payload(text: String): JsonObject = obj(text)

    @Test
    fun `register without a key asks with our unsigned manifest`() {
        val message = obj(LgMessages.register(clientKey = null))
        assertEquals("register", message["type"]!!.jsonPrimitive.content)
        val body = message["payload"]!!.jsonObject
        assertEquals("PROMPT", body["pairingType"]!!.jsonPrimitive.content)
        assertNull(body["client-key"])
        val manifest = body["manifest"]!!.jsonObject
        assertNull("no LG signature is ever sent", manifest["signed"])
        assertNull(manifest["signatures"])
        val permissions = manifest["permissions"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertTrue("CONTROL_INPUT_TEXT" in permissions)
        assertTrue("CONTROL_MOUSE_AND_KEYBOARD" in permissions)
        assertTrue("CONTROL_POWER" in permissions)
    }

    @Test
    fun `register with a saved key sends it`() {
        val body = obj(LgMessages.register("abc"))["payload"]!!.jsonObject
        assertEquals("abc", body["client-key"]!!.jsonPrimitive.content)
    }

    @Test
    fun `requests and subscriptions carry id, type and uri`() {
        val request = obj(LgMessages.request("7", LgUris.TURN_OFF))
        assertEquals("7", request["id"]!!.jsonPrimitive.content)
        assertEquals("request", request["type"]!!.jsonPrimitive.content)
        assertEquals("ssap://system/turnOff", request["uri"]!!.jsonPrimitive.content)
        assertEquals("subscribe", obj(LgMessages.subscribe("8", LgUris.VOLUME))["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a button is a plain text frame ending with a blank line`() {
        assertEquals("type:button\nname:HOME\n\n", LgMessages.button("HOME"))
    }

    @Test
    fun `frames parse, and errors are recognised`() {
        val ok = LgFrame.parse("""{"type":"response","id":"3","payload":{"returnValue":true,"appId":"netflix"}}""")!!
        assertEquals("3", ok.id)
        assertFalse(ok.isError)
        assertTrue(LgFrame.parse("""{"type":"error","id":"4","error":"404 no such service or method","payload":{}}""")!!.isError)
        assertTrue(LgFrame.parse("""{"type":"response","id":"5","payload":{"returnValue":false}}""")!!.isError)
        assertNull(LgFrame.parse("not json"))
    }

    @Test
    fun `registration errors are classified`() {
        assertTrue(LgConnector.classifyError("403 User denied access", wasPrompted = true) is LgConnectResult.Denied)
        assertTrue(LgConnector.classifyError("403 Pairing rejected", wasPrompted = false) is LgConnectResult.Denied)
        assertEquals(LgConnectResult.TimedOut, LgConnector.classifyError("409 cancelled", wasPrompted = true))
        assertTrue(LgConnector.classifyError("400 prevent registering your device with TV", wasPrompted = false) is LgConnectResult.Failed)
    }

    @Test
    fun `power state rules`() {
        assertTrue(LgState.isOn(payload("""{"state":"Active"}""")))
        assertTrue("picture off, TV running", LgState.isOn(payload("""{"state":"Screen Off"}""")))
        assertTrue(LgState.isOn(payload("""{"state":"Screen Saver"}""")))
        assertFalse(LgState.isOn(payload("""{"state":"Active Standby"}""")))
        assertFalse(LgState.isOn(payload("""{"state":"Suspend"}""")))
        assertFalse(LgState.isOn(payload("""{"state":"Power Off"}""")))
        assertFalse("on its way off", LgState.isOn(payload("""{"state":"Active","processing":"Request Power Off"}""")))
        assertFalse(LgState.isOn(payload("""{"state":"Active","processing":"Request Active Standby"}""")))
    }

    @Test
    fun `volume in both shapes, and an external speaker`() {
        assertEquals(12 to false, LgState.volume(payload("""{"volumeStatus":{"volume":12,"muteStatus":false}}""")))
        assertEquals(7 to true, LgState.volume(payload("""{"volume":7,"muted":true}""")))
        assertEquals(null to false, LgState.volume(payload("""{"volume":-1,"muted":false}""")))
        assertNull(LgState.volume(payload("""{"returnValue":true}""")))
    }

    @Test
    fun `addresses and app names`() {
        val info =
            payload("""{"wiredInfo":{"macAddress":"aa:bb:cc:dd:ee:01"},"wifiInfo":{"macAddress":"aa:bb:cc:dd:ee:02"},"p2pInfo":{}}""")
        assertEquals(listOf("aa:bb:cc:dd:ee:01", "aa:bb:cc:dd:ee:02"), LgState.macs(info))
        val points = payload("""{"launchPoints":[{"id":"netflix","title":"Netflix"},{"id":"x"}]}""")
        assertEquals(mapOf("netflix" to "Netflix"), LgState.appNames(points))
    }

    @Test
    fun `the button socket address follows the main socket`() {
        val tv = "wss://192.168.1.20:3001/resources/abc/netinput.pointer.sock"
        assertEquals(tv, LgInputSocket.normalize(tv, LgPort.SECURE))
        assertEquals("ws://192.168.1.20:3000/resources/abc/netinput.pointer.sock", LgInputSocket.normalize(tv, LgPort.PLAIN))
        val other = "ws://192.168.1.20:4000/x"
        assertEquals(other, LgInputSocket.normalize(other, LgPort.SECURE))
    }
}
