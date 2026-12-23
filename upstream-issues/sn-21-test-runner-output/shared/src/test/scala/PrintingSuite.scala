class PrintingSuite extends munit.FunSuite {
  test("prints") {
    println("MARKER-STDOUT from test")
    System.err.println("MARKER-STDERR from test")
  }
}
