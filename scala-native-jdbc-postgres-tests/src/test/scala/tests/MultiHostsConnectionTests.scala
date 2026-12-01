/*
 * Copyright (c) 2007, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.sql.{Connection, DriverManager, ResultSet, SQLException}
import java.util.{Arrays, HashSet, Map, Properties, Set}
import java.util.concurrent.TimeUnit.SECONDS

import org.postgresql.PGProperty
import org.postgresql.hostchooser.{GlobalHostStatusTracker, HostRequirement}
import org.postgresql.hostchooser.HostRequirement.{any, preferPrimary, preferSecondary, primary, secondary}
import org.postgresql.hostchooser.HostStatus.{Primary, Secondary}
import org.postgresql.util.{HostSpec, PSQLException, PSQLState}

import tests.TestUtil.{closeDB, openDB}

/** Ported from pgjdbc's org.postgresql.test.hostchooser.MultiHostsConnectionTest.java.
  *
  * Needs two streaming replicas (hot standbys) of the test server, on secondaryServer1:secondaryPort1
  * and secondaryServer2:secondaryPort2 (system properties; default the test server's host with its
  * port + 1 and + 2, i.e. localhost:5433 and localhost:5434, as pgjdbc's build.properties and its
  * docker/postgres-server CREATE_REPLICAS=yes). Without a reachable secondary 1 the whole suite is
  * assumed away, as in pgjdbc.
  */
class MultiHostsConnectionTests extends munit.FunSuite:
  import MultiHostsConnectionTests.*

  // pgjdbc: no per-test timeout (JUnit has none by default). munit's default is 30 s, which the
  // load-balancing tests (up to 20 reconnects each, some to the unreachable fake1) can exceed.
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")

  private var primaryIp: String = null
  private var secondaryIP: String = null
  private var secondaryIP2: String = null
  private var con: Connection = null
  private var hostStatusMap: Map[HostSpec, Object] = null

  override def beforeAll(): Unit =
    assume(isReplicationInstanceAvailable(), "replication instances (secondary servers) are not available")

  override def beforeEach(context: BeforeEach): Unit =
    // pgjdbc: GlobalHostStatusTracker.class.getDeclaredField("hostStatusMap"), setAccessible, get(null)
    hostStatusMap = HostStatusTrackerAccess.hostStatusMap()

    con = TestUtil.openDB()
    primaryIp = getRemoteHostSpec()
    closeDB(con)

    con = openSecondaryDB()
    secondaryIP = getRemoteHostSpec()
    closeDB(con)

    con = openSecondaryDB2()
    secondaryIP2 = getRemoteHostSpec()
    closeDB(con)

  private def getConnection(hostType: HostRequirement, targets: String*): Connection =
    getConnection(hostType, true, targets*)

  private def getConnection(hostType: HostRequirement, reset: Boolean, targets: String*): Connection =
    getConnection(hostType, reset, false, targets*)

  private def getConnection(hostType: HostRequirement, reset: Boolean, lb: Boolean, targets: String*): Connection =
    TestUtil.closeDB(con)

    if reset then resetGlobalState()

    val props = new Properties()
    PGProperty.USER.set(props, user)
    PGProperty.PASSWORD.set(props, password)
    PGProperty.TARGET_SERVER_TYPE.set(props, hostType.name())
    PGProperty.HOST_RECHECK_SECONDS.set(props, 2)
    if lb then PGProperty.LOAD_BALANCE_HOSTS.set(props, "true")

    val sb = new java.lang.StringBuilder()
    sb.append("jdbc:postgresql://")
    for target <- targets do sb.append(target).append(',')
    sb.setLength(sb.length() - 1)
    sb.append("/")
    sb.append(TestUtil.getDatabase())

    con = DriverManager.getConnection(sb.toString, props)
    con

  private def assertRemote(expectedHost: String): Unit =
    assertEquals(getRemoteHostSpec(), expectedHost)

  private def getRemoteHostSpec(): String =
    val rs = con.createStatement()
      .executeQuery("select inet_server_addr() || ':' || inet_server_port()")
    rs.next()
    rs.getString(1)

  private def assertGlobalState(host: String, status: String): Unit =
    val spec = hostSpec(host)
    if status == null then assert(hostStatusMap.get(spec) == null)
    else assertEquals(hostStatusMap.get(spec).toString, host + "=" + status)

  // Scala Native: pgjdbc compares `Set`s (assertEquals(new HashSet<>(asList(...)), connectedHosts)).
  // In Scala Native 0.5.12's javalib, HashSet.containsAll, and so HashSet.equals, throws
  // UndefinedBehaviorError for any non-empty argument (it eta-expands `contains` in
  // `c.iterator().scalaOps.forall(contains)`; reproduced standalone). The sets are compared as sorted
  // lists instead, which checks the same thing.
  // TODO: compare the sets directly again once the javalib bug is fixed upstream
  private def sortedList(c: java.util.Collection[String]): java.util.List[String] =
    val list = new java.util.ArrayList[String](c)
    java.util.Collections.sort(list)
    list

  private def resetGlobalState(): Unit =
    hostStatusMap.clear()

  test("connectToAny") {
    getConnection(any, fake1, primary1)
    assertRemote(primaryIp)
    assertGlobalState(primary1, "ConnectOK")
    assertGlobalState(fake1, "ConnectFail")

    getConnection(any, fake1, secondary1)
    assertRemote(secondaryIP)
    assertGlobalState(secondary1, "ConnectOK")

    getConnection(any, fake1, primary1)
    assertRemote(primaryIp)
    assertGlobalState(primary1, "ConnectOK")
    assertGlobalState(fake1, "ConnectFail")
  }

  test("connectToMaster") {
    getConnection(primary, true, fake1, primary1, secondary1)
    assertRemote(primaryIp)
    assertGlobalState(fake1, "ConnectFail")
    assertGlobalState(primary1, "Primary")
    assertGlobalState(secondary1, null)

    getConnection(primary, false, fake1, secondary1, primary1)
    assertRemote(primaryIp)
    assertGlobalState(fake1, "ConnectFail") // cached
    assertGlobalState(primary1, "Primary") // connected to primary
    assertGlobalState(secondary1, "Secondary") // was unknown, so tried to connect in order
  }

  test("connectToPrimaryFirst") {
    getConnection(preferPrimary, true, fake1, primary1, secondary1)
    assertRemote(primaryIp)
    assertGlobalState(fake1, "ConnectFail")
    assertGlobalState(primary1, "Primary")
    assertGlobalState(secondary1, null)

    getConnection(primary, false, fake1, secondary1, primary1)
    assertRemote(primaryIp)
    assertGlobalState(fake1, "ConnectFail")
    assertGlobalState(primary1, "Primary")
    assertGlobalState(secondary1, "Secondary") // tried as it was unknown

    getConnection(preferPrimary, true, fake1, secondary1, primary1)
    assertRemote(primaryIp)
    assertGlobalState(fake1, "ConnectFail")
    assertGlobalState(primary1, "Primary")
    assertGlobalState(secondary1, "Secondary")
  }

  test("connectToPrimaryWithReadonlyTransactionMode") {
    con = TestUtil.openPrivilegedDB()
    con.createStatement().execute(
      "ALTER DATABASE " + TestUtil.getDatabase() + " SET default_transaction_read_only=on;"
    )
    try
      getConnection(primary, true, fake1, primary1, secondary1)
    catch
      case e: PSQLException =>
        assertEquals(e.getSQLState(), PSQLState.CONNECTION_UNABLE_TO_CONNECT.getState())
        assertGlobalState(fake1, "ConnectFail")
        assertGlobalState(primary1, "Secondary")
        assertGlobalState(secondary1, "Secondary")
    finally
      con = TestUtil.openPrivilegedDB()
      con.createStatement().execute(
        "BEGIN;"
          + "SET TRANSACTION READ WRITE;"
          + "ALTER DATABASE " + TestUtil.getDatabase() + " SET default_transaction_read_only=off;"
          + "COMMIT;"
      )
      TestUtil.closeDB(con)
  }

  test("connectToSecondary") {
    getConnection(secondary, true, fake1, secondary1, primary1)
    assertRemote(secondaryIP)
    assertGlobalState(fake1, "ConnectFail")
    assertGlobalState(secondary1, "Secondary")
    assertGlobalState(primary1, null)

    getConnection(secondary, false, fake1, primary1, secondary1)
    assertRemote(secondaryIP)
    assertGlobalState(fake1, "ConnectFail") // cached
    assertGlobalState(secondary1, "Secondary") // connected
    assertGlobalState(primary1, "Primary") // tried as it was unknown
  }

  test("connectToSecondaryFirst") {
    getConnection(preferSecondary, true, fake1, secondary1, primary1)
    assertRemote(secondaryIP)
    assertGlobalState(fake1, "ConnectFail")
    assertGlobalState(secondary1, "Secondary")
    assertGlobalState(primary1, null)

    getConnection(secondary, false, fake1, primary1, secondary1)
    assertRemote(secondaryIP)
    assertGlobalState(fake1, "ConnectFail")
    assertGlobalState(secondary1, "Secondary")
    assertGlobalState(primary1, "Primary") // tried as it was unknown

    getConnection(preferSecondary, true, fake1, primary1, secondary1)
    assertRemote(secondaryIP)
    assertGlobalState(fake1, "ConnectFail")
    assertGlobalState(secondary1, "Secondary")
    assertGlobalState(primary1, "Primary")
  }

  test("failedConnection") {
    intercept[PSQLException] {
      getConnection(any, true, fake1)
    }
  }

  test("loadBalancing") {
    val connectedHosts: Set[String] = new HashSet[String]()
    var fake1FoundTried = false
    var i = 0
    var done = false
    while !done && i < 20 do
      getConnection(any, true, true, fake1, primary1, secondary1)
      connectedHosts.add(getRemoteHostSpec())
      fake1FoundTried |= hostStatusMap.containsKey(hostSpec(fake1))
      if connectedHosts.size() == 2 && fake1FoundTried then done = true
      i += 1
    assertEquals(
      sortedList(connectedHosts),
      sortedList(Arrays.asList(primaryIp, secondaryIP)),
      "Never connected to all hosts"
    )
    assert(fake1FoundTried, "Never tried to connect to fake node")
  }

  test("loadBalancing_preferPrimary") {
    val connectedHosts: Set[String] = new HashSet[String]()
    val tryConnectedHosts: Set[HostSpec] = new HashSet[HostSpec]()
    var i = 0
    var done = false
    while !done && i < 20 do
      getConnection(preferPrimary, true, true, fake1, secondary1, secondary2, primary1)
      connectedHosts.add(getRemoteHostSpec())
      tryConnectedHosts.addAll(hostStatusMap.keySet())
      if tryConnectedHosts.size() == 4 then done = true
      i += 1

    assertRemote(primaryIp)
    assertEquals(
      sortedList(connectedHosts),
      sortedList(Arrays.asList(primaryIp)),
      "Connected to hosts other than primary"
    )
    assertEquals(tryConnectedHosts.size(), 4, "Never tried to connect to fake node")

    getConnection(preferPrimary, false, true, fake1, secondary1, primary1)
    assertRemote(primaryIp)

    // connect to secondaries when there's no primary - with load balancing
    connectedHosts.clear()
    i = 0
    done = false
    while !done && i < 20 do
      getConnection(preferPrimary, false, true, fake1, secondary1, secondary2)
      connectedHosts.add(getRemoteHostSpec())
      if connectedHosts.size() == 2 then done = true
      i += 1
    assertEquals(
      sortedList(connectedHosts),
      sortedList(Arrays.asList(secondaryIP, secondaryIP2)),
      "Never connected to all secondary hosts"
    )

    // connect to secondary when there's no primary
    getConnection(preferPrimary, true, true, fake1, secondary1)
    assertRemote(secondaryIP)

    getConnection(preferPrimary, false, true, fake1, secondary1)
    assertRemote(secondaryIP)
  }

  test("loadBalancing_preferSecondary") {
    val connectedHosts: Set[String] = new HashSet[String]()
    val tryConnectedHosts: Set[HostSpec] = new HashSet[HostSpec]()
    var i = 0
    var done = false
    while !done && i < 20 do
      getConnection(preferSecondary, true, true, fake1, primary1, secondary1, secondary2)
      connectedHosts.add(getRemoteHostSpec())
      tryConnectedHosts.addAll(hostStatusMap.keySet())
      if tryConnectedHosts.size() == 4 then done = true
      i += 1
    assertEquals(
      sortedList(connectedHosts),
      sortedList(Arrays.asList(secondaryIP, secondaryIP2)),
      "Never connected to all secondary hosts"
    )
    assertEquals(tryConnectedHosts.size(), 4, "Never tried to connect to fake node")

    getConnection(preferSecondary, false, true, fake1, primary1, secondary1)
    assertRemote(secondaryIP)
    connectedHosts.clear()
    i = 0
    done = false
    while !done && i < 20 do
      getConnection(preferSecondary, false, true, fake1, primary1, secondary1, secondary2)
      connectedHosts.add(getRemoteHostSpec())
      if connectedHosts.size() == 2 then done = true
      i += 1
    assertEquals(
      sortedList(connectedHosts),
      sortedList(Arrays.asList(secondaryIP, secondaryIP2)),
      "Never connected to all secondary hosts"
    )

    // connect to primary when there's no secondary
    getConnection(preferSecondary, true, true, fake1, primary1)
    assertRemote(primaryIp)

    getConnection(preferSecondary, false, true, fake1, primary1)
    assertRemote(primaryIp)
  }

  test("loadBalancing_secondary") {
    val connectedHosts: Set[String] = new HashSet[String]()
    val tryConnectedHosts: Set[HostSpec] = new HashSet[HostSpec]()
    var i = 0
    var done = false
    while !done && i < 20 do
      getConnection(secondary, true, true, fake1, primary1, secondary1, secondary2)
      connectedHosts.add(getRemoteHostSpec())
      tryConnectedHosts.addAll(hostStatusMap.keySet())
      if tryConnectedHosts.size() == 4 then done = true
      i += 1
    assertEquals(
      sortedList(connectedHosts),
      sortedList(Arrays.asList(secondaryIP, secondaryIP2)),
      "Did not attempt to connect to all secondary hosts"
    )
    assertEquals(tryConnectedHosts.size(), 4, "Did not attempt to connect to primary and fake node")

    getConnection(preferSecondary, false, true, fake1, primary1, secondary1)
    assertRemote(secondaryIP)
    connectedHosts.clear()
    i = 0
    done = false
    while !done && i < 20 do
      getConnection(secondary, false, true, fake1, primary1, secondary1, secondary2)
      connectedHosts.add(getRemoteHostSpec())
      if connectedHosts.size() == 2 then done = true
      i += 1
    assertEquals(
      sortedList(connectedHosts),
      sortedList(Arrays.asList(secondaryIP, secondaryIP2)),
      "Did not connect to all secondary hosts"
    )
  }

  test("hostRechecks") {
    GlobalHostStatusTracker.reportHostStatus(hostSpec(primary1), Secondary)
    GlobalHostStatusTracker.reportHostStatus(hostSpec(secondary1), Primary)
    GlobalHostStatusTracker.reportHostStatus(hostSpec(fake1), Secondary)

    intercept[SQLException] {
      getConnection(primary, false, fake1, secondary1, primary1)
    }

    GlobalHostStatusTracker.reportHostStatus(hostSpec(primary1), Secondary)
    GlobalHostStatusTracker.reportHostStatus(hostSpec(secondary1), Primary)
    GlobalHostStatusTracker.reportHostStatus(hostSpec(fake1), Secondary)

    SECONDS.sleep(3)

    getConnection(primary, false, secondary1, fake1, primary1)
    assertRemote(primaryIp)
  }

  test("noGoodHostsRechecksEverything") {
    GlobalHostStatusTracker.reportHostStatus(hostSpec(primary1), Secondary)
    GlobalHostStatusTracker.reportHostStatus(hostSpec(secondary1), Secondary)
    GlobalHostStatusTracker.reportHostStatus(hostSpec(fake1), Secondary)

    getConnection(primary, false, secondary1, fake1, primary1)
    assertRemote(primaryIp)
  }

end MultiHostsConnectionTests

object MultiHostsConnectionTests:
  private val user: String = TestUtil.getUser()
  private val password: String = TestUtil.getPassword()
  private val primary1: String = TestUtil.getServer() + ":" + TestUtil.getPort()
  private val secondary1: String = getSecondaryServer1() + ":" + getSecondaryPort1()
  private val secondary2: String = getSecondaryServer2() + ":" + getSecondaryPort2()
  private val fake1: String = "127.127.217.217:1"

  private def isReplicationInstanceAvailable(): Boolean =
    try
      val connection = openSecondaryDB()
      closeDB(connection)
      true
    catch
      case _: Exception => false

  private def openSecondaryDB(): Connection =
    TestUtil.initDriver()

    val props = userAndPassword()
    TestUtil.setTestUrlProperty(props, PGProperty.PG_HOST, getSecondaryServer1())
    TestUtil.setTestUrlProperty(props, PGProperty.PG_PORT, String.valueOf(getSecondaryPort1()))

    openDB(props)

  private def userAndPassword(): Properties =
    val props = new Properties()

    PGProperty.USER.set(props, TestUtil.getUser())
    PGProperty.PASSWORD.set(props, TestUtil.getPassword())
    props

  private def getSecondaryServer1(): String =
    System.getProperty("secondaryServer1", TestUtil.getServer())

  // our TestUtil.getPort() returns the port as a String (pgjdbc: int)
  private def getSecondaryPort1(): Int =
    Integer.parseInt(System.getProperty("secondaryPort1", String.valueOf(TestUtil.getPort().toInt + 1)))

  private def openSecondaryDB2(): Connection =
    TestUtil.initDriver()

    val props = userAndPassword()
    TestUtil.setTestUrlProperty(props, PGProperty.PG_HOST, getSecondaryServer2())
    TestUtil.setTestUrlProperty(props, PGProperty.PG_PORT, String.valueOf(getSecondaryPort2()))
    openDB(props)

  private def getSecondaryServer2(): String =
    System.getProperty("secondaryServer2", TestUtil.getServer())

  private def getSecondaryPort2(): Int =
    Integer.parseInt(System.getProperty("secondaryPort2", String.valueOf(TestUtil.getPort().toInt + 2)))

  private def hostSpec(host: String): HostSpec =
    val split = host.indexOf(':')
    new HostSpec(host.substring(0, split), Integer.parseInt(host.substring(split + 1)))

  def isMaster(con: Connection): Boolean =
    val rs = con.createStatement().executeQuery("show transaction_read_only")
    rs.next()
    "off" == rs.getString(1)

end MultiHostsConnectionTests
