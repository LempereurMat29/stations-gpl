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
