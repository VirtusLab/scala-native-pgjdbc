package java.sql

/** Interface used to indicate that this object represents a Sharding Key (JDK 9+). Shimmed from
  * the Java SE API spec: an empty marker interface, needed so that the `Connection` sharding-key
  * default methods link on Scala Native.
  */
trait ShardingKey
