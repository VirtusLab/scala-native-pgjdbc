package java.sql

/** The interface that every driver class must implement.
  */
trait Driver {

  /** Attempts to make a database connection to the given URL.
    */
  def connect(url: String, info: java.util.Properties): Connection

  /** Retrieves whether the driver thinks that it can open a connection to the
    * given URL.
    */
  def acceptsURL(url: String): Boolean

  /** Retrieves information about the possible properties for this driver.
    */
  def getPropertyInfo(
      url: String,
      info: java.util.Properties
  ): scala.Array[DriverPropertyInfo]

  /** Retrieves the driver's major version number.
    */
  def getMajorVersion(): Int

  /** Retrieves the driver's minor version number.
    */
  def getMinorVersion(): Int

  /** Reports whether this driver is a genuine JDBC CompliantTM driver.
    */
  def jdbcCompliant(): Boolean

  /** Return the parent Logger of all the Loggers used by this driver.
    *
    * @since 1.7
    */
  @throws[SQLFeatureNotSupportedException]
  def getParentLogger(): java.util.logging.Logger
}

/** DriverPropertyInfo is used to provide information about the properties that
  * can be specified when connecting to a database.
  *
  * Mirrors the JDK class: public mutable fields `name`, `description`,
  * `required`, `value` and `choices`, and a `(name, value)` constructor. Code
  * compiled against the JDK's `java.sql.DriverPropertyInfo` accesses these
  * fields directly, and Scala Native gives the fields of `var`s public scope,
  * so they link against this class.
  */
class DriverPropertyInfo(
    /** The name of the property. */
    var name: String,
    /** The `value` field specifies the current value of the property, based on
      * a combination of the information supplied to the method
      * `getPropertyInfo`, the Java environment, and the driver-supplied default
      * values. This field may be null if no value is known.
      */
    var value: String | Null
) {

  /** A brief description of the property, which may be null. */
  var description: String | Null = null

  /** The `required` field is `true` if a value must be supplied for this
    * property during `Driver.connect` and `false` otherwise.
    */
  var required: Boolean = false

  /** An array of possible values if the value for the field
    * `DriverPropertyInfo.value` may be selected from a particular set of
    * values; otherwise null.
    */
  var choices: scala.Array[String] | Null = null
}
