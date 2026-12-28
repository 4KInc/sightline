package com.heartlinmachado.sightline.relay

import org.junit.Assert.assertEquals
import org.junit.Test

class CallerTest {
    @Test fun noHeaderUsesTheSocketAddress() = assertEquals("10.1.2.3", callerFrom(null, "10.1.2.3"))

    @Test fun oneAddressIsTheClient() = assertEquals("203.0.113.7", callerFrom("203.0.113.7", "169.254.1.1"))

    @Test fun aSpoofedFirstEntryIsIgnored() =
        // A client sends its own made-up header; Google's front end appends the real address.
        assertEquals("203.0.113.7", callerFrom("1.1.1.1, 203.0.113.7", "169.254.1.1"))

    @Test fun behindALoadBalancerTheClientIsSecondFromTheRight() =
        assertEquals("203.0.113.7", callerFrom("1.1.1.1,203.0.113.7,34.120.0.1", "169.254.1.1", trustedHops = 2))

    @Test fun tooFewEntriesFallsBack() = assertEquals("169.254.1.1", callerFrom("203.0.113.7", "169.254.1.1", trustedHops = 2))

    @Test fun blankEntriesAreSkipped() = assertEquals("203.0.113.7", callerFrom(" , 203.0.113.7 , ", "169.254.1.1"))
}
