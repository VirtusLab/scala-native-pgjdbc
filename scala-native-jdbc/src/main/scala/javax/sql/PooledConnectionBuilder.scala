/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.sql

// Mirrors javax.sql.PooledConnectionBuilder of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait PooledConnectionBuilder {
  def user(username: String): PooledConnectionBuilder

  def password(password: String): PooledConnectionBuilder

  def shardingKey(shardingKey: java.sql.ShardingKey): PooledConnectionBuilder

  def superShardingKey(superShardingKey: java.sql.ShardingKey): PooledConnectionBuilder

  @throws[java.sql.SQLException]
  def build(): PooledConnection
}
