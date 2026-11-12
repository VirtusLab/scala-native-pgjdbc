package bench

object Main {
  def main(args: Array[String]): Unit = {
    val cfg = Config.fromEnv()
    println(s"== platform: ${Platform.name}")
    Platform.info(cfg).foreach(l => println(s"  $l"))

    val jdbc = new JdbcWorkloads(cfg)
    jdbc.seed()

    val contenders = (Platform.jdbcContender -> jdbc.workloads) :: Platform.extraContenders(cfg)
    for ((contender, workloads) <- contenders) {
      println(s"== $contender")
      for (w <- workloads if cfg.selected(w))
        Harness.report(contender, w, Harness.run(contender, w))
    }
  }
}
