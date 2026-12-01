/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.nio.file.attribute

import java.util.{Collections, EnumSet, HashSet, Objects, Set => JSet}

/** JDK-shaped `java.nio.file.attribute.AclEntry` for Scala Native.
  *
  * Shadows javalib's empty `AclEntry` with the JDK's API (type, principal, permissions, flags and
  * the builder), which pgjdbc's `BaseX509KeyManager` and its tests use. javalib provides no ACL
  * file attribute view on POSIX systems, so these entries are only built, never applied.
  */
final class AclEntry private (
    tpe: AclEntryType,
    who: UserPrincipal,
    perms: JSet[AclEntryPermission],
    flgs: JSet[AclEntryFlag]
) {

  def `type`(): AclEntryType = tpe

  def principal(): UserPrincipal = who

  def permissions(): JSet[AclEntryPermission] = new HashSet[AclEntryPermission](perms)

  def flags(): JSet[AclEntryFlag] = new HashSet[AclEntryFlag](flgs)

  override def equals(ob: Any): Boolean = ob match {
    case other: AclEntry =>
      tpe == other.`type`() && who == other.principal() && perms == other.permissions() &&
        flgs == other.flags()
    case _ => false
  }

  override def hashCode(): Int = Objects.hash(tpe, who, perms, flgs)

  override def toString(): String = {
    val sb = new java.lang.StringBuilder
    sb.append(who.getName()).append(':')
    val pit = perms.iterator()
    while (pit.hasNext()) {
      sb.append(pit.next().name())
      if (pit.hasNext()) sb.append('/')
    }
    sb.append(':')
    if (!flgs.isEmpty()) {
      val fit = flgs.iterator()
      while (fit.hasNext()) {
        sb.append(fit.next().name())
        if (fit.hasNext()) sb.append('/')
      }
      sb.append(':')
    }
    sb.append(tpe.name())
    sb.toString
  }
}

object AclEntry {

  /** Builds an [[AclEntry]]; type and principal are required. */
  final class Builder private[AclEntry] (
      private var tpe: AclEntryType,
      private var who: UserPrincipal,
      private var perms: JSet[AclEntryPermission],
      private var flgs: JSet[AclEntryFlag]
  ) {

    def build(): AclEntry = {
      if (tpe == null) throw new IllegalStateException("Missing type component")
      if (who == null) throw new IllegalStateException("Missing who component")
      new AclEntry(tpe, who, perms, flgs)
    }

    def setType(`type`: AclEntryType): Builder = {
      if (`type` == null) throw new NullPointerException()
      tpe = `type`
      this
    }

    def setPrincipal(who: UserPrincipal): Builder = {
      if (who == null) throw new NullPointerException()
      this.who = who
      this
    }

    def setPermissions(perms: JSet[AclEntryPermission]): Builder = {
      val copy =
        if (perms.isEmpty()) EnumSet.noneOf(classOf[AclEntryPermission]) else EnumSet.copyOf(perms)
      this.perms = copy
      this
    }

    def setPermissions(perms: AclEntryPermission*): Builder = {
      val set = EnumSet.noneOf(classOf[AclEntryPermission])
      perms.foreach(p => set.add(Objects.requireNonNull(p)))
      this.perms = set
      this
    }

    def setFlags(flags: JSet[AclEntryFlag]): Builder = {
      val copy = if (flags.isEmpty()) EnumSet.noneOf(classOf[AclEntryFlag]) else EnumSet.copyOf(flags)
      this.flgs = copy
      this
    }

    def setFlags(flags: AclEntryFlag*): Builder = {
      val set = EnumSet.noneOf(classOf[AclEntryFlag])
      flags.foreach(f => set.add(Objects.requireNonNull(f)))
      this.flgs = set
      this
    }
  }

  def newBuilder(): Builder =
    new Builder(null, null, Collections.emptySet[AclEntryPermission](), Collections.emptySet[AclEntryFlag]())

  def newBuilder(entry: AclEntry): Builder =
    new Builder(entry.`type`(), entry.principal(), entry.permissions(), entry.flags())
}
