package bench

object Platform {
  val name = "JVM"
  val jdbcContender = "pgjdbc (JVM)"

  def info(cfg: Config): List[String] = List(
    s"java ${System.getProperty("java.version")} (${System.getProperty("java.vm.name")})",
    s"pgjdbc ${org.postgresql.util.DriverInfo.DRIVER_VERSION}"
  )

  def extraContenders(cfg: Config): List[(String, List[Workload])] = Nil
}
