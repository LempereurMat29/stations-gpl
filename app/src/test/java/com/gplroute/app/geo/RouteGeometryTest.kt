package com.gplroute.app.geo

import com.gplroute.app.data.Station
import com.gplroute.app.data.StationFinder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteGeometryTest {
    // Trajet simplifié Brest -> Morlaix -> Saint-Brieuc -> Rennes
    private val route = IndexedRoute(listOf(
        LatLon(48.3904, -4.4861), LatLon(48.5770, -3.8280),
        LatLon(48.5136, -2.7603), LatLon(48.1173, -1.6778),
    ))

    private fun st(id: String, lat: Double, lon: Double) =
        Station(id, "adr $id", "ville", "00000", LatLon(lat, lon), 1.0, null)

    @Test fun haversineBrestRennes() {
        val d = IndexedRoute.haversine(LatLon(48.3904, -4.4861), LatLon(48.1173, -1.6778))
        assertEquals(210_000.0, d, 3_000.0)
    }

    @Test fun pointOnRouteIsAtZeroDistance() {
        val m = route.match(LatLon(48.5770, -3.8280))!!
        assertEquals(0.0, m.distanceToRouteM, 1.0)
        assertEquals(route.cumulative[1], m.distanceAlongRouteM, 1.0)
    }

    @Test fun pointOffsetNorthIsAtExpectedDistance() {
        // 0.045° de latitude ≈ 5 km au nord du point Morlaix
        val m = route.match(LatLon(48.6220, -3.8280))!!
        assertEquals(5_000.0, m.distanceToRouteM, 300.0)
    }

    @Test fun farPointIsRejected() {
        assertNull(route.match(LatLon(43.6, 1.44), 5_000.0)) // Toulouse
    }

    @Test fun stationsAreSortedAlongRoute() {
        val stations = listOf(
            st("rennes", 48.12, -1.68),
            st("brest", 48.39, -4.48),
            st("stbrieuc", 48.52, -2.76),
            st("paris", 48.85, 2.35),
        )
        val res = StationFinder.alongRoute(route, stations, 5_000.0)
        assertEquals(listOf("brest", "stbrieuc", "rennes"), res.map { it.station.id })
        assertTrue(res.zipWithNext().all { (a, b) -> a.distanceFromStartM <= b.distanceFromStartM })
    }
}

class RouteDedupTest {
    private val direct = com.gplroute.app.data.Route(
        listOf(LatLon(48.39, -4.49), LatLon(48.11, -1.68), LatLon(48.0, 0.2)), 0.0, 0.0)
    private val sameWithMorePoints = com.gplroute.app.data.Route(
        listOf(LatLon(48.39, -4.49), LatLon(48.1101, -1.6801), LatLon(48.11, -1.68), LatLon(48.0, 0.2)), 0.0, 0.0)
    private val viaNantes = com.gplroute.app.data.Route(
        listOf(LatLon(48.39, -4.49), LatLon(47.22, -1.55), LatLon(48.0, 0.2)), 0.0, 0.0)

    @Test fun duplicatesAreRemovedAndDifferentRoutesKept() {
        val res = com.gplroute.app.data.RouteDedup.distinct(listOf(direct, sameWithMorePoints, viaNantes))
        assertEquals(listOf(direct, viaNantes), res)
    }
}

class PolylineTest {
    @Test fun decodesGooglePrecision5Example() {
        // Exemple de la doc Google : (38.5,-120.2), (40.7,-120.95), (43.252,-126.453)
        val pts = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@", 5)
        assertEquals(3, pts.size)
        assertEquals(38.5, pts[0].lat, 1e-6); assertEquals(-120.2, pts[0].lon, 1e-6)
        assertEquals(43.252, pts[2].lat, 1e-6); assertEquals(-126.453, pts[2].lon, 1e-6)
    }
}

class StationInfoTest {
    private val hours = com.gplroute.app.data.WeekHours(mapOf(
        1 to com.gplroute.app.data.DayHours(false, listOf(7 * 60 to 12 * 60, 14 * 60 to 19 * 60)), // lundi
        6 to com.gplroute.app.data.DayHours(false, listOf(22 * 60 to 2 * 60)),                   // samedi, après minuit
        7 to com.gplroute.app.data.DayHours(true, emptyList()),                                  // dimanche fermé
    ))
    private fun t(day: Int, h: Int, m: Int = 0) =
        java.time.LocalDateTime.of(2026, 12, 14 + day - 1, h, m) // 14/12/2026 = lundi

    @Test fun openingHours() {
        assertEquals(true, hours.isOpenAt(t(1, 8)))
        assertEquals(false, hours.isOpenAt(t(1, 13)))
        assertEquals(false, hours.isOpenAt(t(1, 19, 30)))
        assertEquals(true, hours.isOpenAt(t(6, 23)))
        assertEquals(true, hours.isOpenAt(t(7, 1)))   // plage du samedi qui déborde
        assertEquals(false, hours.isOpenAt(t(7, 10)))
        assertNull(hours.isOpenAt(t(3, 10)))          // mercredi inconnu
    }

    @Test fun parseTime() {
        assertEquals(7 * 60 + 30, com.gplroute.app.data.WeekHours.parseTime("07.30"))
        assertEquals(19 * 60, com.gplroute.app.data.WeekHours.parseTime("19:00"))
    }

    @Test fun staleness() {
        val now = java.time.LocalDateTime.of(2026, 12, 18, 10, 0)
        assertTrue(com.gplroute.app.data.PriceAge.isStale("2026-12-01T08:00:00", now))
        assertEquals(false, com.gplroute.app.data.PriceAge.isStale("2026-12-17T08:00:00", now))
        assertEquals(false, com.gplroute.app.data.PriceAge.isStale(null, now))
    }
}

class FuelPlannerTest {
    private fun st(id: String, km: Double) = com.gplroute.app.data.StationOnRoute(
        com.gplroute.app.data.Station(id, "", "", "", LatLon(0.0, 0.0), 1.0, null), 0.0, km * 1000)

    // 40 L à 10 L/100 = 400 km d'autonomie pleine ; réserve 30 km
    private fun settings(level: Double) = com.gplroute.app.data.FuelSettings(40.0, 10.0, level)

    @Test fun noStopNeeded() {
        val p = com.gplroute.app.data.FuelPlanner.plan(300_000.0, listOf(st("a", 100.0)), settings(100.0))
        assertTrue(p.stops.isEmpty())
        assertEquals(100_000.0, p.arrivalRangeM!!, 1.0)
    }

    @Test fun picksFarthestReachableStation() {
        // départ à 50 % = 200 km : atteignables a (80) et b (160), pas c (250)
        val stations = listOf(st("a", 80.0), st("b", 160.0), st("c", 250.0), st("d", 500.0))
        val p = com.gplroute.app.data.FuelPlanner.plan(600_000.0, stations, settings(50.0))
        assertEquals(listOf("b", "d"), p.stops.map { it.station.id })
        assertEquals(40_000.0, p.rangeAtStation["b"]!!, 1.0)
        assertTrue(p.arrivalRangeM!! > 0)
    }

    @Test fun shortfallWhenNoStationInReach() {
        val p = com.gplroute.app.data.FuelPlanner.plan(800_000.0, listOf(st("a", 600.0)), settings(50.0))
        assertNull(p.arrivalRangeM)
        assertEquals(170_000.0, p.shortfallFromM!!, 1.0)
        assertTrue(p.rangeAtStation["a"]!! < 0)
    }
}

class PriceStatusTest {
    private val now = java.time.LocalDateTime.of(2026, 12, 19, 8, 0)
    @Test fun statuses() {
        val pa = com.gplroute.app.data.PriceAge
        assertEquals(com.gplroute.app.data.PriceStatus.FRESH, pa.status("2026-12-18T09:00:00", null, now))
        // cas de Pleyben : GPL au 06/08, gazole au 18/12
        assertEquals(com.gplroute.app.data.PriceStatus.UNCHANGED, pa.status("2026-08-06 14:13:41", "2026-12-18 08:55:23", now))
        assertEquals(com.gplroute.app.data.PriceStatus.STALE, pa.status("2026-08-06T14:13:41", "2026-09-01T10:00:00", now))
        assertEquals(com.gplroute.app.data.PriceStatus.STALE, pa.status("2026-08-06T14:13:41", null, now))
    }
}

class HolidaysTest {
    private val h = com.gplroute.app.data.Holidays
    private fun d(y: Int, m: Int, day: Int) = java.time.LocalDate.of(y, m, day)

    @Test fun easterDates() {
        assertEquals(d(2026, 4, 5), h.easter(2026))
        assertEquals(d(2027, 3, 28), h.easter(2027))
        assertEquals(d(2024, 3, 31), h.easter(2024))
    }

    @Test fun mothersDay() {
        assertEquals(d(2026, 5, 31), h.mothersDay(2026))
        assertEquals(d(2024, 5, 26), h.mothersDay(2024))
    }

    @Test fun holidaysByDate() {
        assertEquals("Noël", h.at(d(2026, 12, 20))?.name)
        assertEquals("Nouvel An", h.at(d(2027, 1, 1))?.name)
        assertEquals("Pâques", h.at(d(2027, 3, 25))?.name)
        assertEquals("Halloween", h.at(d(2026, 10, 31))?.name)
        assertNull(h.at(d(2026, 9, 15)))
    }
}

class UpdateCheckerTest {
    @Test fun parsesBuildNumber() {
        assertEquals(21, com.gplroute.app.data.UpdateChecker.buildNumber("v1.0.21"))
        assertNull(com.gplroute.app.data.UpdateChecker.buildNumber("latest"))
    }
}

class PriceTiersTest {
    @org.junit.Test
    fun threeTiers() {
        val t = com.gplroute.app.data.PriceTiers.of(listOf(0.99, 1.01, 1.03, 1.05, 1.09, 1.14))
        org.junit.Assert.assertEquals(com.gplroute.app.data.PriceTier.CHEAP, t.tier(0.99))
        org.junit.Assert.assertEquals(com.gplroute.app.data.PriceTier.CHEAP, t.tier(1.01))
        org.junit.Assert.assertEquals(com.gplroute.app.data.PriceTier.MEDIUM, t.tier(1.05))
        org.junit.Assert.assertEquals(com.gplroute.app.data.PriceTier.EXPENSIVE, t.tier(1.14))
    }

    @org.junit.Test
    fun samePricesAreCheap() {
        val t = com.gplroute.app.data.PriceTiers.of(listOf(1.0, 1.0, 1.0))
        org.junit.Assert.assertEquals(com.gplroute.app.data.PriceTier.CHEAP, t.tier(1.0))
    }

    @org.junit.Test
    fun brandInitials() {
        org.junit.Assert.assertEquals("TE", com.gplroute.app.data.BrandStyle.initials("TotalEnergies Express", ""))
        org.junit.Assert.assertEquals("LE", com.gplroute.app.data.BrandStyle.initials("E.Leclerc", ""))
        org.junit.Assert.assertEquals(0xFFC8102E, com.gplroute.app.data.BrandStyle.color("Intermarché Pleyben"))
    }
}
