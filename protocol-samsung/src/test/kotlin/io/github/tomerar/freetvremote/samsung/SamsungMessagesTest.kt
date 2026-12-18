package io.github.tomerar.freetvremote.samsung

import io.github.tomerar.freetvremote.core.net.SsdpProbe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SamsungMessagesTest {
    private fun params(json: String) = Json.parseToJsonElement(json).jsonObject["params"]!!.jsonObject

    private fun method(json: String) =
        Json
            .parseToJsonElement(json)
            .jsonObject["method"]!!
            .jsonPrimitive.content

    @Test
    fun `a key tap is a remote-control click`() {
        val json = SamsungMessages.key("KEY_VOLUP")
        assertEquals("ms.remote.control", method(json))
        val p = params(json)
        assertEquals("Click", p["Cmd"]!!.jsonPrimitive.content)
        assertEquals("KEY_VOLUP", p["DataOfCmd"]!!.jsonPrimitive.content)
        assertEquals("false", p["Option"]!!.jsonPrimitive.content)
        assertEquals("SendRemoteKey", p["TypeOfRemote"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a hold is a press and a release`() {
        assertEquals("Press", params(SamsungMessages.key("KEY_UP", SamsungMessages.KeyCommand.PRESS))["Cmd"]!!.jsonPrimitive.content)
        assertEquals("Release", params(SamsungMessages.key("KEY_UP", SamsungMessages.KeyCommand.RELEASE))["Cmd"]!!.jsonPrimitive.content)
    }

    @Test
    fun `text is base64 of utf-8, hebrew included`() {
        val p = params(SamsungMessages.text("שלום"))
        assertEquals(
            "שלום",
            String(
                java.util.Base64
                    .getDecoder()
                    .decode(p["Cmd"]!!.jsonPrimitive.content),
                Charsets.UTF_8,
            ),
        )
        assertEquals("base64", p["DataOfCmd"]!!.jsonPrimitive.content)
        assertEquals("SendInputString", p["TypeOfRemote"]!!.jsonPrimitive.content)
    }

    @Test
    fun `an app launch is an emit to the host`() {
        val json = SamsungMessages.launchApp("111299001912")
        assertEquals("ms.channel.emit", method(json))
        val p = params(json)
        assertEquals("ed.apps.launch", p["event"]!!.jsonPrimitive.content)
        assertEquals("host", p["to"]!!.jsonPrimitive.content)
        val data = p["data"]!!.jsonObject
        assertEquals("111299001912", data["appId"]!!.jsonPrimitive.content)
        assertEquals("DEEP_LINK", data["action_type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `the connect event carries the token`() {
        val event = SamsungEvent.parse("""{"event":"ms.channel.connect","data":{"id":"x","token":"12345678"}}""")!!
        assertEquals(SamsungEvent.CONNECT, event.event)
        assertEquals("12345678", event.token)
        assertNull(SamsungEvent.parse("""{"event":"ms.channel.connect","data":{"id":"x"}}""")!!.token)
        assertNull(SamsungEvent.parse("not json"))
    }

    @Test
    fun `the channel url carries a base64 name, and the token only on the secure port`() {
        val secure = SamsungConnector.channelUrl("10.0.0.7", 8002, "Free TV Remote", "999").toString()
        assertEquals("https://10.0.0.7:8002/api/v2/channels/samsung.remote.control?name=RnJlZSBUViBSZW1vdGU%3D&token=999", secure)
        val plain = SamsungConnector.channelUrl("10.0.0.7", 8001, "Free TV Remote", "999").toString()
        assertEquals("http://10.0.0.7:8001/api/v2/channels/samsung.remote.control?name=RnJlZSBUViBSZW1vdGU%3D", plain)
    }

    @Test
    fun `device info reads the fields that exist and leaves the rest null`() {
        val info =
            SamsungDeviceInfo.parse(
                """{"device":{"name":"[TV] Samsung 7 Series","modelName":"UE65RU7100","OS":"Tizen",""" +
                    """"PowerState":"on","TokenAuthSupport":"true"}}""",
            )!!
        assertEquals("UE65RU7100", info.modelName)
        assertEquals("on", info.powerState)
        assertEquals(true, info.tokenAuthSupport)
        assertNull(info.frameTv)
    }

    @Test
    fun `ssdp answers are parsed, anything else is ignored`() {
        val answer =
            "HTTP/1.1 200 OK\r\nST: urn:samsung.com:device:RemoteControlReceiver:1\r\nSERVER: SHP, UPnP/1.0\r\n" +
                "LOCATION: http://10.0.0.7:7676/rcr/\r\nUSN: uuid:abc\r\n\r\n"
        val r = SsdpProbe.parse(answer, "10.0.0.7")!!
        assertEquals("urn:samsung.com:device:RemoteControlReceiver:1", r.searchTarget)
        assertEquals("http://10.0.0.7:7676/rcr/", r.location)
        assertNull(SsdpProbe.parse("NOTIFY * HTTP/1.1\r\n", "10.0.0.7"))
    }
}
