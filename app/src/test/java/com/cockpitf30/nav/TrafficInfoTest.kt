package com.cockpitf30.nav

import com.cockpitf30.assistant.WebAnswer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TrafficInfoTest {
    @Test fun roads() {
        assertEquals("A-4", TrafficInfo.roadQuestion("hay atasco en la a cuatro"))
        assertEquals("A-4", TrafficInfo.roadQuestion("pregúntale a Google si hay atasco en A4"))
        assertEquals("AP-7", TrafficInfo.roadQuestion("¿cómo está el tráfico en la AP-7?"))
        assertEquals("N-401", TrafficInfo.roadQuestion("retenciones en la n cuatrocientos uno"))
        assertEquals("A-31", TrafficInfo.roadQuestion("hay retenciones en la a treinta y uno"))
        assertEquals("M-40", TrafficInfo.roadQuestion("atasco en la m cuarenta"))
        assertNull(TrafficInfo.roadQuestion("hay un atasco a cinco kilómetros"))
        assertNull(TrafficInfo.roadQuestion("qué tiempo hace en la a cuatro"))
    }

    @Test fun parsesDatex() {
        val xml = """<?xml version="1.0"?>
<d2:payload xmlns:d2="x" xmlns:sit="s" xmlns:loc="l" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
 <sit:situation><sit:situationRecord xsi:type="sit:AbnormalTraffic" id="1">
   <sit:abnormalTrafficType>queuingTraffic</sit:abnormalTrafficType>
   <loc:roadInformation><loc:roadName>A-4</loc:roadName></loc:roadInformation>
   <loc:kilometrePoint>25.3</loc:kilometrePoint><loc:municipality>Valdemoro</loc:municipality>
   <loc:tpegDirection>negative</loc:tpegDirection>
 </sit:situationRecord>
 <sit:situationRecord xsi:type="sit:MaintenanceWorks" id="2">
   <loc:roadInformation><loc:roadName>A-4</loc:roadName></loc:roadInformation><loc:kilometrePoint>300</loc:kilometrePoint>
 </sit:situationRecord>
 <sit:situationRecord xsi:type="sit:Accident" id="3"><loc:roadName>A-5</loc:roadName></sit:situationRecord>
 </sit:situation></d2:payload>"""
        val list = TrafficInfo.parse(xml.byteInputStream())
        assertEquals(3, list.size)
        assertEquals("A-4", list[0].road)
        assertEquals("queuingTraffic", list[0].detail)
        assertEquals("Valdemoro", list[0].place)
        assertEquals("decreciente", list[0].direction)
    }

    @Test fun serpBlocks() {
        val o = JSONObject("""{"text_blocks":[{"type":"paragraph","snippet":"Hay retenciones en la A-4"},{"type":"list","list":[{"title":"Valdemoro","snippet":"km 25"}]}]}""")
        assertEquals("Hay retenciones en la A-4. Valdemoro: km 25.", WebAnswer.overviewText(o))
        assertEquals("Madrid, Soleado, 12 grados", WebAnswer.answerBoxText(JSONObject("""{"location":"Madrid","weather":"Soleado","temperature":"12"}""")))
        assertTrue(WebAnswer.answerBoxText(JSONObject("""{"answer":"Canberra"}""")) == "Canberra")
    }
}
