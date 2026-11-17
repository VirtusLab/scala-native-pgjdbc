package javax.sql.rowset.serial

import java.sql.SQLException

/** `javax.sql.rowset.serial.SerialException` for Scala Native, whose javalib has no
  * `javax.sql.rowset`. Written from the Java SE 17 API specification (not from JDK sources).
  */
class SerialException(msg: String) extends SQLException(msg):
  def this() = this(null)
