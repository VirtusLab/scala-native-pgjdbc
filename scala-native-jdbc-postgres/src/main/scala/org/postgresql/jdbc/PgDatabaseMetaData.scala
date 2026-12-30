/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.jdbc

import org.postgresql.util.internal.Nullness.castNonNull

import org.postgresql.Driver
import org.postgresql.core.BaseStatement
import org.postgresql.core.Field
import org.postgresql.core.Oid
import org.postgresql.core.ServerVersion
import org.postgresql.core.Tuple
import org.postgresql.core.TypeInfo
import org.postgresql.util.ByteConverter
import org.postgresql.util.DriverInfo
import org.postgresql.util.GT
import org.postgresql.util.JdbcBlackHole
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.lang.StringBuilder
import java.math.BigInteger
import java.nio.charset.Charset
import java.sql.Array as SqlArray
import java.sql.Connection
import java.sql.DatabaseMetaData
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.RowIdLifetime
import java.sql.SQLException
import java.sql.Statement
import java.sql.Types
import java.util.ArrayList
import java.util.Arrays
import java.util.Collections
import java.util.Comparator
import java.util.HashMap
import java.util.Iterator
import java.util.List
import java.util.Locale
import java.util.Map
import java.util.StringTokenizer

import scala.annotation.nowarn

class PgDatabaseMetaData(
    protected[jdbc] val connection: PgConnection // The connection association
) extends DatabaseMetaData {

  private var keywords: String | Null = null

  private var nameDataLength: Int = 0 // length for name datatype
  private var indexMaxKeys: Int = 0 // maximum number of keys in an index.

  @throws[SQLException]
  protected[jdbc] def getMaxIndexKeys(): Int = {
    if (indexMaxKeys == 0) {
      var sql: String = null
      sql = "SELECT setting FROM pg_catalog.pg_settings WHERE name='max_index_keys'"

      val stmt: Statement = connection.createStatement()
      var rs: ResultSet | Null = null
      try {
        rs = stmt.executeQuery(sql)
        if (!rs.next()) {
          stmt.close()
          throw new PSQLException(
            GT.tr(
              "Unable to determine a value for MaxIndexKeys due to missing system catalog data."
            ),
            PSQLState.UNEXPECTED_ERROR
          )
        }
        indexMaxKeys = rs.getInt(1)
      } finally {
        JdbcBlackHole.close(rs)
        JdbcBlackHole.close(stmt)
      }
    }
    indexMaxKeys
  }

  @throws[SQLException]
  protected[jdbc] def getMaxNameLength(): Int = {
    if (nameDataLength == 0) {
      var sql: String = null
      sql = "SELECT t.typlen FROM pg_catalog.pg_type t, pg_catalog.pg_namespace n " +
        "WHERE t.typnamespace=n.oid AND t.typname='name' AND n.nspname='pg_catalog'"

      val stmt: Statement = connection.createStatement()
      var rs: ResultSet | Null = null
      try {
        rs = stmt.executeQuery(sql)
        if (!rs.next()) {
          throw new PSQLException(
            GT.tr("Unable to find name datatype in the system catalogs."),
            PSQLState.UNEXPECTED_ERROR
          )
        }
        nameDataLength = rs.getInt("typlen")
      } finally {
        JdbcBlackHole.close(rs)
        JdbcBlackHole.close(stmt)
      }
    }
    nameDataLength - 1
  }

  @throws[SQLException]
  override def allProceduresAreCallable(): Boolean = {
    true // For now...
  }

  @throws[SQLException]
  override def allTablesAreSelectable(): Boolean = {
    true // For now...
  }

  @throws[SQLException]
  override def getURL(): String = {
    connection.getURL()
  }

  @throws[SQLException]
  override def getUserName(): String = {
    connection.getUserName()
  }

  @throws[SQLException]
  override def isReadOnly(): Boolean = {
    connection.isReadOnly()
  }

  @throws[SQLException]
  override def nullsAreSortedHigh(): Boolean = {
    true
  }

  @throws[SQLException]
  override def nullsAreSortedLow(): Boolean = {
    false
  }

  @throws[SQLException]
  override def nullsAreSortedAtStart(): Boolean = {
    false
  }

  @throws[SQLException]
  override def nullsAreSortedAtEnd(): Boolean = {
    false
  }

  /** Retrieves the name of this database product. We hope that it is PostgreSQL, so we return that
    * explicitly.
    *
    * @return "PostgreSQL"
    */
  @throws[SQLException]
  override def getDatabaseProductName(): String = {
    "PostgreSQL"
  }

  @throws[SQLException]
  override def getDatabaseProductVersion(): String = {
    connection.getDBVersionNumber()
  }

  override def getDriverName(): String = {
    DriverInfo.DRIVER_NAME
  }

  override def getDriverVersion(): String = {
    DriverInfo.DRIVER_VERSION
  }

  override def getDriverMajorVersion(): Int = {
    DriverInfo.MAJOR_VERSION
  }

  override def getDriverMinorVersion(): Int = {
    DriverInfo.MINOR_VERSION
  }

  /** Does the database store tables in a local file? No - it stores them in a file on the server.
    *
    * @return true if so
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def usesLocalFiles(): Boolean = {
    false
  }

  /** Does the database use a file for each table? Well, not really, since it doesn't use local files.
    *
    * @return true if so
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def usesLocalFilePerTable(): Boolean = {
    false
  }

  /** Does the database treat mixed case unquoted SQL identifiers as case sensitive and as a result
    * store them in mixed case? A JDBC-Compliant driver will always return false.
    *
    * @return true if so
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def supportsMixedCaseIdentifiers(): Boolean = {
    false
  }

  @throws[SQLException]
  override def storesUpperCaseIdentifiers(): Boolean = {
    false
  }

  @throws[SQLException]
  override def storesLowerCaseIdentifiers(): Boolean = {
    true
  }

  @throws[SQLException]
  override def storesMixedCaseIdentifiers(): Boolean = {
    false
  }

  /** Does the database treat mixed case quoted SQL identifiers as case sensitive and as a result
    * store them in mixed case? A JDBC compliant driver will always return true.
    *
    * @return true if so
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def supportsMixedCaseQuotedIdentifiers(): Boolean = {
    true
  }

  @throws[SQLException]
  override def storesUpperCaseQuotedIdentifiers(): Boolean = {
    false
  }

  @throws[SQLException]
  override def storesLowerCaseQuotedIdentifiers(): Boolean = {
    false
  }

  @throws[SQLException]
  override def storesMixedCaseQuotedIdentifiers(): Boolean = {
    false
  }

  /** What is the string used to quote SQL identifiers? This returns a space if identifier quoting
    * isn't supported. A JDBC Compliant driver will always use a double quote character.
    *
    * @return the quoting string
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def getIdentifierQuoteString(): String = {
    "\""
  }

  /** {@inheritDoc}
    *
    * <p>From PostgreSQL 9.0+ return the keywords from pg_catalog.pg_get_keywords()</p>
    *
    * @return a comma separated list of keywords we use
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def getSQLKeywords(): String = {
    connection.checkClosed()
    var keywords: String | Null = this.keywords
    if (keywords == null) {
      if (connection.haveMinimumServerVersion(ServerVersion.v9_0)) {
        // Exclude SQL:2003 keywords (https://github.com/ronsavage/SQL/blob/master/sql-2003-2.bnf)
        // from the returned list, ugly but required by jdbc spec.
        val sql: String = "select string_agg(word, ',') from pg_catalog.pg_get_keywords() " +
          "where word <> ALL ('{a,abs,absolute,action,ada,add,admin,after,all,allocate,alter," +
          "always,and,any,are,array,as,asc,asensitive,assertion,assignment,asymmetric,at,atomic," +
          "attribute,attributes,authorization,avg,before,begin,bernoulli,between,bigint,binary," +
          "blob,boolean,both,breadth,by,c,call,called,cardinality,cascade,cascaded,case,cast," +
          "catalog,catalog_name,ceil,ceiling,chain,char,char_length,character,character_length," +
          "character_set_catalog,character_set_name,character_set_schema,characteristics," +
          "characters,check,checked,class_origin,clob,close,coalesce,cobol,code_units,collate," +
          "collation,collation_catalog,collation_name,collation_schema,collect,column," +
          "column_name,command_function,command_function_code,commit,committed,condition," +
          "condition_number,connect,connection_name,constraint,constraint_catalog,constraint_name," +
          "constraint_schema,constraints,constructors,contains,continue,convert,corr," +
          "corresponding,count,covar_pop,covar_samp,create,cross,cube,cume_dist,current," +
          "current_collation,current_date,current_default_transform_group,current_path," +
          "current_role,current_time,current_timestamp,current_transform_group_for_type,current_user," +
          "cursor,cursor_name,cycle,data,date,datetime_interval_code,datetime_interval_precision," +
          "day,deallocate,dec,decimal,declare,default,defaults,deferrable,deferred,defined,definer," +
          "degree,delete,dense_rank,depth,deref,derived,desc,describe,descriptor,deterministic," +
          "diagnostics,disconnect,dispatch,distinct,domain,double,drop,dynamic,dynamic_function," +
          "dynamic_function_code,each,element,else,end,end-exec,equals,escape,every,except," +
          "exception,exclude,excluding,exec,execute,exists,exp,external,extract,false,fetch,filter," +
          "final,first,float,floor,following,for,foreign,fortran,found,free,from,full,function," +
          "fusion,g,general,get,global,go,goto,grant,granted,group,grouping,having,hierarchy,hold," +
          "hour,identity,immediate,implementation,in,including,increment,indicator,initially," +
          "inner,inout,input,insensitive,insert,instance,instantiable,int,integer,intersect," +
          "intersection,interval,into,invoker,is,isolation,join,k,key,key_member,key_type,language," +
          "large,last,lateral,leading,left,length,level,like,ln,local,localtime,localtimestamp," +
          "locator,lower,m,map,match,matched,max,maxvalue,member,merge,message_length," +
          "message_octet_length,message_text,method,min,minute,minvalue,mod,modifies,module,month," +
          "more,multiset,mumps,name,names,national,natural,nchar,nclob,nesting,new,next,no,none," +
          "normalize,normalized,not,\"null\",nullable,nullif,nulls,number,numeric,object," +
          "octet_length,octets,of,old,on,only,open,option,options,or,order,ordering,ordinality," +
          "others,out,outer,output,over,overlaps,overlay,overriding,pad,parameter,parameter_mode," +
          "parameter_name,parameter_ordinal_position,parameter_specific_catalog," +
          "parameter_specific_name,parameter_specific_schema,partial,partition,pascal,path," +
          "percent_rank,percentile_cont,percentile_disc,placing,pli,position,power,preceding," +
          "precision,prepare,preserve,primary,prior,privileges,procedure,public,range,rank,read," +
          "reads,real,recursive,ref,references,referencing,regr_avgx,regr_avgy,regr_count," +
          "regr_intercept,regr_r2,regr_slope,regr_sxx,regr_sxy,regr_syy,relative,release," +
          "repeatable,restart,result,return,returned_cardinality,returned_length," +
          "returned_octet_length,returned_sqlstate,returns,revoke,right,role,rollback,rollup," +
          "routine,routine_catalog,routine_name,routine_schema,row,row_count,row_number,rows," +
          "savepoint,scale,schema,schema_name,scope_catalog,scope_name,scope_schema,scroll," +
          "search,second,section,security,select,self,sensitive,sequence,serializable,server_name," +
          "session,session_user,set,sets,similar,simple,size,smallint,some,source,space,specific," +
          "specific_name,specifictype,sql,sqlexception,sqlstate,sqlwarning,sqrt,start,state," +
          "statement,static,stddev_pop,stddev_samp,structure,style,subclass_origin,submultiset," +
          "substring,sum,symmetric,system,system_user,table,table_name,tablesample,temporary,then," +
          "ties,time,timestamp,timezone_hour,timezone_minute,to,top_level_count,trailing," +
          "transaction,transaction_active,transactions_committed,transactions_rolled_back," +
          "transform,transforms,translate,translation,treat,trigger,trigger_catalog,trigger_name," +
          "trigger_schema,trim,true,type,uescape,unbounded,uncommitted,under,union,unique,unknown," +
          "unnamed,unnest,update,upper,usage,user,user_defined_type_catalog,user_defined_type_code," +
          "user_defined_type_name,user_defined_type_schema,using,value,values,var_pop,var_samp," +
          "varchar,varying,view,when,whenever,where,width_bucket,window,with,within,without,work," +
          "write,year,zone}'::text[])"

        var stmt: Statement | Null = null
        var rs: ResultSet | Null = null
        try {
          stmt = connection.createStatement()
          rs = stmt.executeQuery(sql)
          if (!rs.next()) {
            throw new PSQLException(
              GT.tr("Unable to find keywords in the system catalogs."),
              PSQLState.UNEXPECTED_ERROR
            )
          }
          keywords = rs.getString(1)
        } finally {
          JdbcBlackHole.close(rs)
          JdbcBlackHole.close(stmt)
        }
      } else {
        // Static list from PG8.2 src/backend/parser/keywords.c with SQL:2003 excluded.
        keywords = "abort,access,aggregate,also,analyse,analyze,backward,bit,cache,checkpoint,class," +
          "cluster,comment,concurrently,connection,conversion,copy,csv,database,delimiter," +
          "delimiters,disable,do,enable,encoding,encrypted,exclusive,explain,force,forward,freeze," +
          "greatest,handler,header,if,ilike,immutable,implicit,index,indexes,inherit,inherits," +
          "instead,isnull,least,limit,listen,load,location,lock,mode,move,nothing,notify,notnull," +
          "nowait,off,offset,oids,operator,owned,owner,password,prepared,procedural,quote,reassign," +
          "recheck,reindex,rename,replace,reset,restrict,returning,rule,setof,share,show,stable," +
          "statistics,stdin,stdout,storage,strict,sysid,tablespace,temp,template,truncate,trusted," +
          "unencrypted,unlisten,until,vacuum,valid,validator,verbose,volatile"
      }
      this.keywords = castNonNull(keywords)
    }
    keywords
  }

  @throws[SQLException]
  @nowarn("cat=deprecation")
  override def getNumericFunctions(): String = {
    EscapedFunctions.ABS + ',' + EscapedFunctions.ACOS + ',' + EscapedFunctions.ASIN + ',' +
      EscapedFunctions.ATAN + ',' + EscapedFunctions.ATAN2 + ',' + EscapedFunctions.CEILING +
      ',' + EscapedFunctions.COS + ',' + EscapedFunctions.COT + ',' + EscapedFunctions.DEGREES +
      ',' + EscapedFunctions.EXP + ',' + EscapedFunctions.FLOOR + ',' + EscapedFunctions.LOG +
      ',' + EscapedFunctions.LOG10 + ',' + EscapedFunctions.MOD + ',' + EscapedFunctions.PI +
      ',' + EscapedFunctions.POWER + ',' + EscapedFunctions.RADIANS + ',' +
      EscapedFunctions.ROUND + ',' + EscapedFunctions.SIGN + ',' + EscapedFunctions.SIN + ',' +
      EscapedFunctions.SQRT + ',' + EscapedFunctions.TAN + ',' + EscapedFunctions.TRUNCATE

  }

  @throws[SQLException]
  @nowarn("cat=deprecation")
  override def getStringFunctions(): String = {
    var funcs: String = EscapedFunctions.ASCII + ',' + EscapedFunctions.CHAR + ',' +
      EscapedFunctions.CONCAT + ',' + EscapedFunctions.LCASE + ',' + EscapedFunctions.LEFT + ',' +
      EscapedFunctions.LENGTH + ',' + EscapedFunctions.LTRIM + ',' + EscapedFunctions.REPEAT +
      ',' + EscapedFunctions.RTRIM + ',' + EscapedFunctions.SPACE + ',' +
      EscapedFunctions.SUBSTRING + ',' + EscapedFunctions.UCASE

    // Currently these don't work correctly with parameterized
    // arguments, so leave them out. They reorder the arguments
    // when rewriting the query, but no translation layer is provided,
    // so a setObject(N, obj) will not go to the correct parameter.
    // ','+EscapedFunctions.INSERT+','+EscapedFunctions.LOCATE+
    // ','+EscapedFunctions.RIGHT+

    funcs += "" + ',' + EscapedFunctions.REPLACE

    funcs
  }

  @throws[SQLException]
  @nowarn("cat=deprecation")
  override def getSystemFunctions(): String = {
    EscapedFunctions.DATABASE + ',' + EscapedFunctions.IFNULL + ',' + EscapedFunctions.USER
  }

  @throws[SQLException]
  @nowarn("cat=deprecation")
  override def getTimeDateFunctions(): String = {
    var timeDateFuncs: String = EscapedFunctions.CURDATE + ',' + EscapedFunctions.CURTIME + ',' +
      EscapedFunctions.DAYNAME + ',' + EscapedFunctions.DAYOFMONTH + ',' +
      EscapedFunctions.DAYOFWEEK + ',' + EscapedFunctions.DAYOFYEAR + ',' +
      EscapedFunctions.HOUR + ',' + EscapedFunctions.MINUTE + ',' + EscapedFunctions.MONTH + ',' +
      EscapedFunctions.MONTHNAME + ',' + EscapedFunctions.NOW + ',' + EscapedFunctions.QUARTER +
      ',' + EscapedFunctions.SECOND + ',' + EscapedFunctions.WEEK + ',' + EscapedFunctions.YEAR

    timeDateFuncs += "" + ',' + EscapedFunctions.TIMESTAMPADD

    // +','+EscapedFunctions.TIMESTAMPDIFF;

    timeDateFuncs
  }

  @throws[SQLException]
  override def getSearchStringEscape(): String = {
    // This method originally returned "\\\\" assuming that it
    // would be fed directly into pg's input parser so it would
    // need two backslashes. This isn't how it's supposed to be
    // used though. If passed as a PreparedStatement parameter
    // or fed to a DatabaseMetaData method then double backslashes
    // are incorrect. If you're feeding something directly into
    // a query you are responsible for correctly escaping it.
    // With 8.2+ this escaping is a little trickier because you
    // must know the setting of standard_conforming_strings, but
    // that's not our problem.

    "\\"
  }

  /** {@inheritDoc}
    *
    * <p>Postgresql allows any high-bit character to be used in an unquoted identifier, so we can't
    * possibly list them all.</p>
    *
    * <p>From the file src/backend/parser/scan.l, an identifier is ident_start [A-Za-z\200-\377_]
    * ident_cont [A-Za-z\200-\377_0-9\$] identifier {ident_start}{ident_cont}*</p>
    *
    * @return a string containing the extra characters
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def getExtraNameCharacters(): String = {
    ""
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 6.1+
    */
  @throws[SQLException]
  override def supportsAlterTableWithAddColumn(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.3+
    */
  @throws[SQLException]
  override def supportsAlterTableWithDropColumn(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsColumnAliasing(): Boolean = {
    true
  }

  @throws[SQLException]
  override def nullPlusNonNullIsNull(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsConvert(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsConvert(fromType: Int, toType: Int): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsTableCorrelationNames(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsDifferentTableCorrelationNames(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsExpressionsInOrderBy(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 6.4+
    */
  @throws[SQLException]
  override def supportsOrderByUnrelated(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsGroupBy(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 6.4+
    */
  @throws[SQLException]
  override def supportsGroupByUnrelated(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 6.4+
    */
  @throws[SQLException]
  override def supportsGroupByBeyondSelect(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.1+
    */
  @throws[SQLException]
  override def supportsLikeEscapeClause(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsMultipleResultSets(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsMultipleTransactions(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsNonNullableColumns(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * <p>This grammar is defined at:
    * <a href="http://www.microsoft.com/msdn/sdk/platforms/doc/odbc/src/intropr.htm">
    *     http://www.microsoft.com/msdn/sdk/platforms/doc/odbc/src/intropr.htm</a></p>
    *
    * <p>In Appendix C. From this description, we seem to support the ODBC minimal (Level 0) grammar.</p>
    *
    * @return true
    */
  @throws[SQLException]
  override def supportsMinimumSQLGrammar(): Boolean = {
    true
  }

  /** Does this driver support the Core ODBC SQL grammar. We need SQL-92 conformance for this.
    *
    * @return false
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def supportsCoreSQLGrammar(): Boolean = {
    false
  }

  /** Does this driver support the Extended (Level 2) ODBC SQL grammar. We don't conform to the Core
    * (Level 1), so we can't conform to the Extended SQL Grammar.
    *
    * @return false
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def supportsExtendedSQLGrammar(): Boolean = {
    false
  }

  /** Does this driver support the ANSI-92 entry level SQL grammar? All JDBC Compliant drivers must
    * return true. We currently report false until 'schema' support is added. Then this should be
    * changed to return true, since we will be mostly compliant (probably more compliant than many
    * other databases) And since this is a requirement for all JDBC drivers we need to get to the
    * point where we can return true.
    *
    * @return true if connected to PostgreSQL 7.3+
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def supportsANSI92EntryLevelSQL(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return false
    */
  @throws[SQLException]
  override def supportsANSI92IntermediateSQL(): Boolean = {
    false
  }

  /** {@inheritDoc}
    *
    * @return false
    */
  @throws[SQLException]
  override def supportsANSI92FullSQL(): Boolean = {
    false
  }

  /** Is the SQL Integrity Enhancement Facility supported? Our best guess is that this means support
    * for constraints
    *
    * @return true
    *
    * @exception SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def supportsIntegrityEnhancementFacility(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.1+
    */
  @throws[SQLException]
  override def supportsOuterJoins(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.1+
    */
  @throws[SQLException]
  override def supportsFullOuterJoins(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.1+
    */
  @throws[SQLException]
  override def supportsLimitedOuterJoins(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * <p>PostgreSQL doesn't have schemas, but when it does, we'll use the term "schema".</p>
    *
    * @return {@code "schema"}
    */
  @throws[SQLException]
  override def getSchemaTerm(): String = {
    "schema"
  }

  /** {@inheritDoc}
    *
    * @return {@code "function"}
    */
  @throws[SQLException]
  override def getProcedureTerm(): String = {
    "function"
  }

  /** {@inheritDoc}
    *
    * @return {@code "database"}
    */
  @throws[SQLException]
  override def getCatalogTerm(): String = {
    "database"
  }

  @throws[SQLException]
  override def isCatalogAtStart(): Boolean = {
    true
  }

  @throws[SQLException]
  override def getCatalogSeparator(): String = {
    "."
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.3+
    */
  @throws[SQLException]
  override def supportsSchemasInDataManipulation(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.3+
    */
  @throws[SQLException]
  override def supportsSchemasInProcedureCalls(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.3+
    */
  @throws[SQLException]
  override def supportsSchemasInTableDefinitions(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.3+
    */
  @throws[SQLException]
  override def supportsSchemasInIndexDefinitions(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.3+
    */
  @throws[SQLException]
  override def supportsSchemasInPrivilegeDefinitions(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsCatalogsInDataManipulation(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsCatalogsInProcedureCalls(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsCatalogsInTableDefinitions(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsCatalogsInIndexDefinitions(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsCatalogsInPrivilegeDefinitions(): Boolean = {
    false
  }

  /** We support cursors for gets only it seems. I dont see a method to get a positioned delete.
    *
    * @return false
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def supportsPositionedDelete(): Boolean = {
    false // For now...
  }

  @throws[SQLException]
  override def supportsPositionedUpdate(): Boolean = {
    false // For now...
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 6.5+
    */
  @throws[SQLException]
  override def supportsSelectForUpdate(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsStoredProcedures(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsSubqueriesInComparisons(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsSubqueriesInExists(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsSubqueriesInIns(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsSubqueriesInQuantifieds(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.1+
    */
  @throws[SQLException]
  override def supportsCorrelatedSubqueries(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 6.3+
    */
  @throws[SQLException]
  override def supportsUnion(): Boolean = {
    true // since 6.3
  }

  /** {@inheritDoc}
    *
    * @return true if connected to PostgreSQL 7.1+
    */
  @throws[SQLException]
  override def supportsUnionAll(): Boolean = {
    true
  }

  /** {@inheritDoc} In PostgreSQL, Cursors are only open within transactions.
    */
  @throws[SQLException]
  override def supportsOpenCursorsAcrossCommit(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsOpenCursorsAcrossRollback(): Boolean = {
    false
  }

  /** {@inheritDoc}
    *
    * <p>Can statements remain open across commits? They may, but this driver cannot guarantee that. In
    * further reflection. we are talking a Statement object here, so the answer is yes, since the
    * Statement is only a vehicle to ExecSQL()</p>
    *
    * @return true
    */
  @throws[SQLException]
  override def supportsOpenStatementsAcrossCommit(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * <p>Can statements remain open across rollbacks? They may, but this driver cannot guarantee that.
    * In further contemplation, we are talking a Statement object here, so the answer is yes, since
    * the Statement is only a vehicle to ExecSQL() in Connection</p>
    *
    * @return true
    */
  @throws[SQLException]
  override def supportsOpenStatementsAcrossRollback(): Boolean = {
    true
  }

  @throws[SQLException]
  override def getMaxCharLiteralLength(): Int = {
    0 // no limit
  }

  @throws[SQLException]
  override def getMaxBinaryLiteralLength(): Int = {
    0 // no limit
  }

  @throws[SQLException]
  override def getMaxColumnNameLength(): Int = {
    getMaxNameLength()
  }

  @throws[SQLException]
  override def getMaxColumnsInGroupBy(): Int = {
    0 // no limit
  }

  @throws[SQLException]
  override def getMaxColumnsInIndex(): Int = {
    getMaxIndexKeys()
  }

  @throws[SQLException]
  override def getMaxColumnsInOrderBy(): Int = {
    0 // no limit
  }

  @throws[SQLException]
  override def getMaxColumnsInSelect(): Int = {
    0 // no limit
  }

  /** {@inheritDoc} What is the maximum number of columns in a table? From the CREATE TABLE reference
    * page...
    *
    * <p>"The new class is created as a heap with no initial data. A class can have no more than 1600
    * attributes (realistically, this is limited by the fact that tuple sizes must be less than 8192
    * bytes)..."</p>
    *
    * @return the max columns
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def getMaxColumnsInTable(): Int = {
    1600
  }

  /** {@inheritDoc} How many active connection can we have at a time to this database? Well, since it
    * depends on postmaster, which just does a listen() followed by an accept() and fork(), its
    * basically very high. Unless the system runs out of processes, it can be 65535 (the number of
    * aux. ports on a TCP/IP system). I will return 8192 since that is what even the largest system
    * can realistically handle,
    *
    * @return the maximum number of connections
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def getMaxConnections(): Int = {
    8192
  }

  @throws[SQLException]
  override def getMaxCursorNameLength(): Int = {
    getMaxNameLength()
  }

  @throws[SQLException]
  override def getMaxIndexLength(): Int = {
    0 // no limit (larger than an int anyway)
  }

  @throws[SQLException]
  override def getMaxSchemaNameLength(): Int = {
    getMaxNameLength()
  }

  @throws[SQLException]
  override def getMaxProcedureNameLength(): Int = {
    getMaxNameLength()
  }

  @throws[SQLException]
  override def getMaxCatalogNameLength(): Int = {
    getMaxNameLength()
  }

  @throws[SQLException]
  override def getMaxRowSize(): Int = {
    1073741824 // 1 GB
  }

  @throws[SQLException]
  override def doesMaxRowSizeIncludeBlobs(): Boolean = {
    false
  }

  @throws[SQLException]
  override def getMaxStatementLength(): Int = {
    0 // actually whatever fits in size_t
  }

  @throws[SQLException]
  override def getMaxStatements(): Int = {
    0
  }

  @throws[SQLException]
  override def getMaxTableNameLength(): Int = {
    getMaxNameLength()
  }

  @throws[SQLException]
  override def getMaxTablesInSelect(): Int = {
    0 // no limit
  }

  @throws[SQLException]
  override def getMaxUserNameLength(): Int = {
    getMaxNameLength()
  }

  @throws[SQLException]
  override def getDefaultTransactionIsolation(): Int = {
    val sql: String =
      "SELECT setting FROM pg_catalog.pg_settings WHERE name='default_transaction_isolation'"

    // Scala: expansion of Java try-with-resources (Statement stmt; ResultSet rs): resources are
    // closed in reverse order and close() failures are added as suppressed to a primary exception.
    val stmt: Statement = connection.createStatement()
    var primary: Throwable | Null = null
    try {
      val rs: ResultSet = stmt.executeQuery(sql)
      var primaryRs: Throwable | Null = null
      try {
        var level: String | Null = null
        if (rs.next()) {
          level = rs.getString(1)
        }
        if (level == null) {
          throw new PSQLException(
            GT.tr(
              "Unable to determine a value for DefaultTransactionIsolation due to missing " +
                " entry in pg_catalog.pg_settings WHERE name='default_transaction_isolation'."
            ),
            PSQLState.UNEXPECTED_ERROR
          )
        }
        // PostgreSQL returns the value in lower case, so using "toLowerCase" here would be
        // slightly more efficient.
        level.toLowerCase(Locale.ROOT) match {
          case "read uncommitted" =>
            Connection.TRANSACTION_READ_UNCOMMITTED
          case "repeatable read" =>
            Connection.TRANSACTION_REPEATABLE_READ
          case "serializable" =>
            Connection.TRANSACTION_SERIALIZABLE
          case "read committed" | _ => // Best guess.
            Connection.TRANSACTION_READ_COMMITTED
        }
      } catch {
        case t: Throwable =>
          primaryRs = t
          throw t
      } finally {
        if (primaryRs != null) {
          try rs.close()
          catch { case t2: Throwable => primaryRs.addSuppressed(t2) }
        } else {
          rs.close()
        }
      }
    } catch {
      case t: Throwable =>
        primary = t
        throw t
    } finally {
      if (primary != null) {
        try stmt.close()
        catch { case t2: Throwable => primary.addSuppressed(t2) }
      } else {
        stmt.close()
      }
    }
  }

  @throws[SQLException]
  override def supportsTransactions(): Boolean = {
    true
  }

  /** {@inheritDoc}
    *
    * <p>We only support TRANSACTION_SERIALIZABLE and TRANSACTION_READ_COMMITTED before 8.0; from 8.0
    * READ_UNCOMMITTED and REPEATABLE_READ are accepted aliases for READ_COMMITTED.</p>
    */
  @throws[SQLException]
  override def supportsTransactionIsolationLevel(level: Int): Boolean = {
    level match {
      case Connection.TRANSACTION_READ_UNCOMMITTED | Connection.TRANSACTION_READ_COMMITTED |
          Connection.TRANSACTION_REPEATABLE_READ | Connection.TRANSACTION_SERIALIZABLE =>
        true
      case _ =>
        false
    }
  }

  @throws[SQLException]
  override def supportsDataDefinitionAndDataManipulationTransactions(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsDataManipulationTransactionsOnly(): Boolean = {
    false
  }

  /** Does a data definition statement within a transaction force the transaction to commit? It seems
    * to mean something like:
    *
    * <pre>
    * CREATE TABLE T (A INT);
    * INSERT INTO T (A) VALUES (2);
    * BEGIN;
    * UPDATE T SET A = A + 1;
    * CREATE TABLE X (A INT);
    * SELECT A FROM T INTO X;
    * COMMIT;
    * </pre>
    *
    * <p>Does the CREATE TABLE call cause a commit? The answer is no.</p>
    *
    * @return true if so
    * @throws SQLException if a database access error occurs
    */
  @throws[SQLException]
  override def dataDefinitionCausesTransactionCommit(): Boolean = {
    false
  }

  @throws[SQLException]
  override def dataDefinitionIgnoredInTransactions(): Boolean = {
    false
  }

  /** Turn the provided value into a valid string literal for direct inclusion into a query. This
    * includes the single quotes needed around it.
    *
    * @param s input value
    *
    * @return string literal for direct inclusion into a query
    * @throws SQLException if something wrong happens
    */
  @throws[SQLException]
  protected[jdbc] def escapeQuotes(s: String): String = {
    val sb = new StringBuilder()
    if (!connection.getStandardConformingStrings()) {
      sb.append("E")
    }
    sb.append("'")
    sb.append(connection.escapeString(s))
    sb.append("'")
    sb.toString()
  }

  @throws[SQLException]
  override def getProcedures(
      catalog: String | Null,
      schemaPattern: String | Null,
      procedureNamePattern: String | Null
  ): ResultSet = {

    // if the catalog is specified and does not equal the current catalog then return an empty resultset
    if (catalog != null && !catalog.equals(connection.getCatalog())) {
      val columns: Int = 9
      val f = new Array[Field](columns)
      val v: List[Tuple] = new ArrayList[Tuple]()
      f(0) = new Field("PROCEDURE_CAT", Oid.VARCHAR)
      f(1) = new Field("PROCEDURE_SCHEM", Oid.VARCHAR)
      f(2) = new Field("PROCEDURE_NAME", Oid.VARCHAR)
      f(3) = new Field("", Oid.VARCHAR)
      f(4) = new Field("", Oid.VARCHAR)
      f(5) = new Field("", Oid.VARCHAR)
      f(6) = new Field("REMARKS", Oid.VARCHAR)
      f(7) = new Field("PROCEDURE_TYPE", Oid.VARCHAR)
      f(8) = new Field("SPECIFIC_NAME", Oid.VARCHAR)

      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }

    val sql = new StringBuilder(
      // language=sql
      "SELECT current_database() AS \"PROCEDURE_CAT\", " +
        " n.nspname AS \"PROCEDURE_SCHEM\", p.proname AS \"PROCEDURE_NAME\", " +
        "NULL, NULL, NULL, d.description AS \"REMARKS\", " +
        DatabaseMetaData.procedureReturnsResult + " AS \"PROCEDURE_TYPE\", " +
        " p.proname || '_' || p.oid AS \"SPECIFIC_NAME\" " +
        " FROM pg_catalog.pg_namespace n, pg_catalog.pg_proc p " +
        " LEFT JOIN pg_catalog.pg_description d ON (p.oid=d.objoid) " +
        " LEFT JOIN pg_catalog.pg_class c ON (d.classoid=c.oid AND c.relname='pg_proc') " +
        " LEFT JOIN pg_catalog.pg_namespace pn ON (c.relnamespace=pn.oid AND pn.nspname='pg_catalog') " +
        " WHERE p.pronamespace=n.oid "
    )

    val args: List[String] = new ArrayList[String]()
    if (connection.haveMinimumServerVersion(ServerVersion.v11)) {
      sql.append(" AND p.prokind='p'")
    }
    if (schemaPattern != null) {
      sql.append(" AND n.nspname LIKE ?")
      args.add(schemaPattern)
    }
    if (procedureNamePattern != null) {
      sql.append(" AND p.proname LIKE ?")
      args.add(procedureNamePattern)
    }
    if (connection.getHideUnprivilegedObjects()) {
      sql.append(" AND has_function_privilege(p.oid,'EXECUTE')")
    }
    sql.append(" ORDER BY \"PROCEDURE_SCHEM\", \"PROCEDURE_NAME\", p.oid::text ")

    executeMetadataStatement(sql.toString(), args)
  }

  @throws[SQLException]
  override def getProcedureColumns(
      catalog: String | Null,
      schemaPattern: String | Null,
      procedureNamePattern: String | Null,
      columnNamePattern: String | Null
  ): ResultSet = {
    val currentCatalog: String = connection.getCatalog()
    val columns: Int = 20

    val f = new Array[Field](columns)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("PROCEDURE_CAT", Oid.VARCHAR)
    f(1) = new Field("PROCEDURE_SCHEM", Oid.VARCHAR)
    f(2) = new Field("PROCEDURE_NAME", Oid.VARCHAR)
    f(3) = new Field("COLUMN_NAME", Oid.VARCHAR)
    f(4) = new Field("COLUMN_TYPE", Oid.INT2)
    f(5) = new Field("DATA_TYPE", Oid.INT2)
    f(6) = new Field("TYPE_NAME", Oid.VARCHAR)
    f(7) = new Field("PRECISION", Oid.INT4)
    f(8) = new Field("LENGTH", Oid.INT4)
    f(9) = new Field("SCALE", Oid.INT2)
    f(10) = new Field("RADIX", Oid.INT2)
    f(11) = new Field("NULLABLE", Oid.INT2)
    f(12) = new Field("REMARKS", Oid.VARCHAR)
    f(13) = new Field("COLUMN_DEF", Oid.VARCHAR)
    f(14) = new Field("SQL_DATA_TYPE", Oid.INT4)
    f(15) = new Field("SQL_DATETIME_SUB", Oid.INT4)
    f(16) = new Field("CHAR_OCTET_LENGTH", Oid.INT4)
    f(17) = new Field("ORDINAL_POSITION", Oid.INT4)
    f(18) = new Field("IS_NULLABLE", Oid.VARCHAR)
    f(19) = new Field("SPECIFIC_NAME", Oid.VARCHAR)
    // if the catalog is specified and it does not equal the current catalog then just return an empty resultset
    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }
    val sql = new StringBuilder(
      // language = sql
      "SELECT current_database() AS current_database, n.nspname,p.proname,p.prorettype,p.proargtypes, t.typtype,t.typrelid, " +
        " p.proargnames, p.proargmodes, p.proallargtypes, p.oid " +
        " FROM pg_catalog.pg_proc p, pg_catalog.pg_namespace n, pg_catalog.pg_type t " +
        " WHERE p.pronamespace=n.oid AND p.prorettype=t.oid "
    )
    val args: List[String] = new ArrayList[String]()
    if (schemaPattern != null) {
      sql.append(" AND n.nspname LIKE ?")
      args.add(schemaPattern)
    }
    if (procedureNamePattern != null) {
      sql.append(" AND p.proname LIKE ?")
      args.add(procedureNamePattern)
    }
    sql.append(" ORDER BY n.nspname, p.proname, p.oid::text ")

    val isnullableUnknown: Array[Byte] = new Array[Byte](0)

    val catalogName: Array[Byte] = currentCatalog.getBytes(Charset.defaultCharset())
    val stmt: PreparedStatement = prepareMetaDataStatement(sql.toString(), args)
    val rs: ResultSet = stmt.executeQuery()
    while (rs.next()) {
      val schema: Array[Byte] = rs.getBytes("nspname")
      val procedureName: Array[Byte] = rs.getBytes("proname")
      val specificName: Array[Byte] | Null =
        connection.encodeString(rs.getString("proname") + "_" + rs.getString("oid"))
      val returnType: Int = rs.getLong("prorettype").toInt
      val returnTypeType: String | Null = rs.getString("typtype")
      val returnTypeRelid: Int = rs.getLong("typrelid").toInt

      val strArgTypes: String = castNonNull(rs.getString("proargtypes"))
      val st = new StringTokenizer(strArgTypes)
      val argTypes: List[java.lang.Long] = new ArrayList[java.lang.Long]()
      while (st.hasMoreTokens()) {
        argTypes.add(java.lang.Long.valueOf(st.nextToken()))
      }

      var argNames: Array[String] | Null = null
      val argNamesArray: SqlArray | Null = rs.getArray("proargnames")
      if (argNamesArray != null) {
        argNames = argNamesArray.getArray().asInstanceOf[Array[String]]
      }

      var argModes: Array[String] | Null = null
      val argModesArray: SqlArray | Null = rs.getArray("proargmodes")
      if (argModesArray != null) {
        argModes = argModesArray.getArray().asInstanceOf[Array[String]]
      }

      var numArgs: Int = argTypes.size()

      var allArgTypes: Array[java.lang.Long] | Null = null
      val allArgTypesArray: SqlArray | Null = rs.getArray("proallargtypes")
      if (allArgTypesArray != null) {
        allArgTypes = allArgTypesArray.getArray().asInstanceOf[Array[java.lang.Long]]
        numArgs = allArgTypes.length
      }

      // decide if we are returning a single column result.
      if ("b".equals(returnTypeType) || "d".equals(returnTypeType) || "e".equals(returnTypeType) ||
        ("p".equals(returnTypeType) && argModesArray == null)) {
        val tuple = new Array[Array[Byte] | Null](columns)
        tuple(0) = catalogName
        tuple(1) = schema
        tuple(2) = procedureName
        tuple(3) = connection.encodeString("returnValue")
        tuple(4) = connection
          .encodeString(Integer.toString(DatabaseMetaData.procedureColumnReturn))
        tuple(5) = connection
          .encodeString(Integer.toString(connection.getTypeInfo().getSQLType(returnType)))
        tuple(6) = connection.encodeString(connection.getTypeInfo().getPGType(returnType))
        tuple(7) = null
        tuple(8) = null
        tuple(9) = null
        tuple(10) = null
        tuple(11) = connection
          .encodeString(Integer.toString(DatabaseMetaData.procedureNullableUnknown))
        tuple(12) = null
        tuple(17) = connection.encodeString(Integer.toString(0))
        tuple(18) = isnullableUnknown
        tuple(19) = specificName

        v.add(new Tuple(tuple))
      }

      // Add a row for each argument.
      var i: Int = 0
      while (i < numArgs) {
        val tuple = new Array[Array[Byte] | Null](columns)
        tuple(0) = catalogName
        tuple(1) = schema
        tuple(2) = procedureName

        if (argNames != null) {
          tuple(3) = connection.encodeString(argNames(i))
        } else {
          tuple(3) = connection.encodeString("$" + (i + 1))
        }

        var columnMode: Int = DatabaseMetaData.procedureColumnIn
        if (argModes != null && "o".equals(argModes(i))) {
          columnMode = DatabaseMetaData.procedureColumnOut
        } else if (argModes != null && "b".equals(argModes(i))) {
          columnMode = DatabaseMetaData.procedureColumnInOut
        } else if (argModes != null && "t".equals(argModes(i))) {
          columnMode = DatabaseMetaData.procedureColumnReturn
        }

        tuple(4) = connection.encodeString(Integer.toString(columnMode))

        var argOid: Int = 0
        if (allArgTypes != null) {
          argOid = allArgTypes(i).intValue()
        } else {
          argOid = argTypes.get(i).intValue()
        }

        tuple(5) = connection.encodeString(
          Integer.toString(castNonNull(connection.getTypeInfo().getSQLType(argOid)))
        )
        tuple(6) = connection.encodeString(connection.getTypeInfo().getPGType(argOid))
        tuple(7) = null
        tuple(8) = null
        tuple(9) = null
        tuple(10) = null
        tuple(11) =
          connection.encodeString(Integer.toString(DatabaseMetaData.procedureNullableUnknown))
        tuple(12) = null
        tuple(17) = connection.encodeString(Integer.toString(i + 1))
        tuple(18) = isnullableUnknown
        tuple(19) = specificName

        v.add(new Tuple(tuple))
        i += 1
      }

      // if we are returning a multi-column result.
      if ("c".equals(returnTypeType) || ("p".equals(returnTypeType) && argModesArray != null)) {
        val columnstmt: PreparedStatement = connection.prepareStatement(
          "SELECT a.attname,a.atttypid FROM pg_catalog.pg_attribute a " +
            " WHERE a.attrelid = ?" +
            " AND NOT a.attisdropped AND a.attnum > 0 ORDER BY a.attnum "
        )
        columnstmt.setInt(1, returnTypeRelid)
        val columnrs: ResultSet = columnstmt.executeQuery()
        while (columnrs.next()) {
          val columnTypeOid: Int = columnrs.getLong("atttypid").toInt
          val tuple = new Array[Array[Byte] | Null](columns)
          tuple(0) = catalogName
          tuple(1) = schema
          tuple(2) = procedureName
          tuple(3) = columnrs.getBytes("attname")
          tuple(4) = connection
            .encodeString(Integer.toString(DatabaseMetaData.procedureColumnResult))
          tuple(5) = connection
            .encodeString(Integer.toString(connection.getTypeInfo().getSQLType(columnTypeOid)))
          tuple(6) = connection.encodeString(connection.getTypeInfo().getPGType(columnTypeOid))
          tuple(7) = null
          tuple(8) = null
          tuple(9) = null
          tuple(10) = null
          tuple(11) = connection
            .encodeString(Integer.toString(DatabaseMetaData.procedureNullableUnknown))
          tuple(12) = null
          tuple(17) = connection.encodeString(Integer.toString(0))
          tuple(18) = isnullableUnknown
          tuple(19) = specificName

          v.add(new Tuple(tuple))
        }
        columnrs.close()
        columnstmt.close()
      }
    }
    rs.close()
    stmt.close()

    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def getTables(
      catalog: String | Null,
      schemaPattern: String | Null,
      tableNamePattern: String | Null,
      types: Array[String] | Null
  ): ResultSet = {
    var orderby: String = null
    val useSchemas: String = "SCHEMAS"
    val columns: Int = 10
    if (catalog != null && !catalog.equals(connection.getCatalog())) {
      val f = new Array[Field](columns)
      val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff
      f(0) = new Field("TABLE_CAT", Oid.VARCHAR)
      f(1) = new Field("TABLE_SCHEM", Oid.VARCHAR)
      f(2) = new Field("TABLE_NAME", Oid.VARCHAR)
      f(3) = new Field("TABLE_TYPE", Oid.VARCHAR)
      f(4) = new Field("REMARKS", Oid.VARCHAR)
      f(5) = new Field("TYPE_CAT", Oid.VARCHAR)
      f(6) = new Field("TYPE_SCHEM", Oid.VARCHAR)
      f(7) = new Field("TYPE_NAME", Oid.VARCHAR)
      f(8) = new Field("SELF_REFERENCING_COL_NAME", Oid.VARCHAR)
      f(9) = new Field("REF_GENERATION", Oid.VARCHAR)
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }

    val select = new StringBuilder(
      "SELECT current_database() AS \"TABLE_CAT\", n.nspname AS \"TABLE_SCHEM\", c.relname AS \"TABLE_NAME\", " +
        " CASE n.nspname ~ '^pg_' OR n.nspname = 'information_schema' " +
        " WHEN true THEN CASE " +
        " WHEN n.nspname = 'pg_catalog' OR n.nspname = 'information_schema' THEN CASE c.relkind " +
        "  WHEN 'r' THEN 'SYSTEM TABLE' " +
        "  WHEN 'v' THEN 'SYSTEM VIEW' " +
        "  WHEN 'i' THEN 'SYSTEM INDEX' " +
        "  ELSE NULL " +
        "  END " +
        " WHEN n.nspname = 'pg_toast' THEN CASE c.relkind " +
        "  WHEN 'r' THEN 'SYSTEM TOAST TABLE' " +
        "  WHEN 'i' THEN 'SYSTEM TOAST INDEX' " +
        "  ELSE NULL " +
        "  END " +
        " ELSE CASE c.relkind " +
        "  WHEN 'r' THEN 'TEMPORARY TABLE' " +
        "  WHEN 'p' THEN 'TEMPORARY TABLE' " +
        "  WHEN 'i' THEN 'TEMPORARY INDEX' " +
        "  WHEN 'S' THEN 'TEMPORARY SEQUENCE' " +
        "  WHEN 'v' THEN 'TEMPORARY VIEW' " +
        "  ELSE NULL " +
        "  END " +
        " END " +
        " WHEN false THEN CASE c.relkind " +
        " WHEN 'r' THEN 'TABLE' " +
        " WHEN 'p' THEN 'PARTITIONED TABLE' " +
        " WHEN 'i' THEN 'INDEX' " +
        " WHEN 'P' then 'PARTITIONED INDEX' " +
        " WHEN 'S' THEN 'SEQUENCE' " +
        " WHEN 'v' THEN 'VIEW' " +
        " WHEN 'c' THEN 'TYPE' " +
        " WHEN 'f' THEN 'FOREIGN TABLE' " +
        " WHEN 'm' THEN 'MATERIALIZED VIEW' " +
        " ELSE NULL " +
        " END " +
        " ELSE NULL " +
        " END " +
        " AS \"TABLE_TYPE\", d.description AS \"REMARKS\", " +
        " '' as \"TYPE_CAT\", '' as \"TYPE_SCHEM\", '' as \"TYPE_NAME\", " +
        "'' AS \"SELF_REFERENCING_COL_NAME\", '' AS \"REF_GENERATION\" " +
        " FROM pg_catalog.pg_namespace n, pg_catalog.pg_class c " +
        " LEFT JOIN pg_catalog.pg_description d ON (c.oid = d.objoid AND d.objsubid = 0  and d.classoid = 'pg_class'::regclass) " +
        " WHERE c.relnamespace = n.oid "
    )

    val args: List[String] = new ArrayList[String]()
    if (schemaPattern != null) {
      select.append(" AND n.nspname LIKE ?")
      args.add(schemaPattern)
    }

    if (connection.getHideUnprivilegedObjects()) {
      select.append(" AND has_table_privilege(c.oid, ?)")
      // as of https://git.postgresql.org/gitweb/?p=postgresql.git;a=commit;h=fefa76f70fdc75c91f80bddce2df7a8825205962
      // The RULE privilege has been removed
      if (connection.getServerMajorVersion() < ServerVersion.v18.getMajorVersionNumber()) {
        args.add("SELECT, INSERT, UPDATE, DELETE, RULE, REFERENCES, TRIGGER")
      } else {
        args.add("SELECT, INSERT, UPDATE, DELETE, REFERENCES, TRIGGER")
      }
    }

    orderby = " ORDER BY \"TABLE_TYPE\",\"TABLE_SCHEM\",\"TABLE_NAME\" "

    if (tableNamePattern != null) {
      select.append(" AND c.relname LIKE ?")
      args.add(tableNamePattern)
    }

    if (types != null) {
      select.append(" AND (false ")
      for (`type` <- types) {
        val clauses: Map[String, String] | Null = PgDatabaseMetaData.tableTypeClauses.get(`type`)
        if (clauses != null) {
          val clause: String | Null = clauses.get(useSchemas)
          select.append(" OR ( ").append(clause).append(" ) ")
        }
      }
      select.append(") ")
    }
    select.append(orderby)

    executeMetadataStatement(select.toString(), args)
      .unwrap(classOf[PgResultSet])
      .upperCaseFieldLabels()
  }

  @throws[SQLException]
  override def getSchemas(): ResultSet = {
    getSchemas(null, null)
  }

  @throws[SQLException]
  override def getSchemas(catalog: String | Null, schemaPattern: String | Null): ResultSet = {
    if (catalog != null && !catalog.equals(connection.getCatalog())) {
      val columns: Int = 2
      val f = new Array[Field](columns)
      val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff
      f(0) = new Field("TABLE_CAT", Oid.VARCHAR)
      f(1) = new Field("TABLE_SCHEM", Oid.VARCHAR)
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }
    val sql = new StringBuilder(
      // langauge=sql
      "SELECT nspname AS \"TABLE_SCHEM\", current_database() AS \"TABLE_CATALOG\" FROM pg_catalog.pg_namespace " +
        " WHERE nspname <> 'pg_toast' AND (nspname !~ '^pg_temp_' " +
        " OR nspname = (pg_catalog.current_schemas(true))[1]) AND (nspname !~ '^pg_toast_temp_' " +
        " OR nspname = replace((pg_catalog.current_schemas(true))[1], 'pg_temp_', 'pg_toast_temp_')) "
    )
    val args: List[String] = new ArrayList[String](1)
    if (schemaPattern != null) {
      sql.append(" AND nspname LIKE ?")
      args.add(schemaPattern)
    }
    if (connection.getHideUnprivilegedObjects()) {
      sql.append(" AND has_schema_privilege(nspname, 'USAGE, CREATE')")
    }
    sql.append(" ORDER BY \"TABLE_SCHEM\"")

    executeMetadataStatement(sql.toString(), args)
  }

  @throws[SQLException]
  override def getCatalogs(): ResultSet = {
    val sql: String = "SELECT datname AS \"TABLE_CAT\" FROM pg_catalog.pg_database" +
      " WHERE datallowconn = true" +
      " ORDER BY datname"
    createMetaDataStatement().executeQuery(sql)
  }

  @throws[SQLException]
  override def getTableTypes(): ResultSet = {
    val types: Array[String] = PgDatabaseMetaData.tableTypeClauses.keySet().toArray(new Array[String](0))
    Arrays.sort(types.asInstanceOf[Array[Object]])

    val f = new Array[Field](1)
    val v: List[Tuple] = new ArrayList[Tuple]()
    f(0) = new Field("TABLE_TYPE", Oid.VARCHAR)
    for (`type` <- types) {
      val tuple = new Array[Array[Byte] | Null](1)
      tuple(0) = connection.encodeString(`type`)
      v.add(new Tuple(tuple))
    }

    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def getColumns(
      catalog: String | Null,
      schemaPattern: String | Null,
      tableNamePattern: String | Null,
      columnNamePattern: String | Null
  ): ResultSet = {

    val currentCatalog: String = connection.getCatalog()
    val numberOfFields: Int = 24 // JDBC4
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff
    val f = new Array[Field](numberOfFields) // The field descriptors for the new ResultSet

    f(0) = new Field("TABLE_CAT", Oid.VARCHAR)
    f(1) = new Field("TABLE_SCHEM", Oid.VARCHAR)
    f(2) = new Field("TABLE_NAME", Oid.VARCHAR)
    f(3) = new Field("COLUMN_NAME", Oid.VARCHAR)
    f(4) = new Field("DATA_TYPE", Oid.INT2)
    f(5) = new Field("TYPE_NAME", Oid.VARCHAR)
    f(6) = new Field("COLUMN_SIZE", Oid.INT4)
    f(7) = new Field("BUFFER_LENGTH", Oid.VARCHAR)
    f(8) = new Field("DECIMAL_DIGITS", Oid.INT4)
    f(9) = new Field("NUM_PREC_RADIX", Oid.INT4)
    f(10) = new Field("NULLABLE", Oid.INT4)
    f(11) = new Field("REMARKS", Oid.VARCHAR)
    f(12) = new Field("COLUMN_DEF", Oid.VARCHAR)
    f(13) = new Field("SQL_DATA_TYPE", Oid.INT4)
    f(14) = new Field("SQL_DATETIME_SUB", Oid.INT4)
    f(15) = new Field("CHAR_OCTET_LENGTH", Oid.VARCHAR)
    f(16) = new Field("ORDINAL_POSITION", Oid.INT4)
    f(17) = new Field("IS_NULLABLE", Oid.VARCHAR)
    f(18) = new Field("SCOPE_CATALOG", Oid.VARCHAR)
    f(19) = new Field("SCOPE_SCHEMA", Oid.VARCHAR)
    f(20) = new Field("SCOPE_TABLE", Oid.VARCHAR)
    f(21) = new Field("SOURCE_DATA_TYPE", Oid.INT2)
    f(22) = new Field("IS_AUTOINCREMENT", Oid.VARCHAR)
    f(23) = new Field("IS_GENERATEDCOLUMN", Oid.VARCHAR)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }
    val sql = new StringBuilder()
    val args: List[String] = new ArrayList[String]()
    // a.attnum isn't decremented when preceding columns are dropped,
    // so the only way to calculate the correct column number is with
    // window functions, new in 8.4.
    //
    // We want to push as much predicate information below the window
    // function as possible (schema/table names), but must leave
    // column name outside so we correctly count the other columns.
    //
    if (connection.haveMinimumServerVersion(ServerVersion.v8_4)) {
      sql.append("SELECT * FROM (")
    } else {
      sql.append("")
    }

    sql.append(
      "SELECT current_database() AS current_database, n.nspname,c.relname,a.attname,a.atttypid,a.attnotnull " +
        " OR (t.typtype = 'd' AND t.typnotnull) AS attnotnull,a.atttypmod,a.attlen,t.typtypmod,"
    )

    if (connection.haveMinimumServerVersion(ServerVersion.v8_4)) {
      sql.append("row_number() OVER (PARTITION BY a.attrelid ORDER BY a.attnum) AS attnum, ")
    } else {
      sql.append("a.attnum,")
    }

    if (connection.haveMinimumServerVersion(ServerVersion.v10)) {
      sql.append("nullif(a.attidentity, '') as attidentity,")
    } else {
      sql.append("null as attidentity,")
    }

    if (connection.haveMinimumServerVersion(ServerVersion.v12)) {
      sql.append("nullif(a.attgenerated, '') as attgenerated,")
    } else {
      sql.append("null as attgenerated,")
    }

    sql.append(
      // language=sql
      "pg_catalog.pg_get_expr(def.adbin, def.adrelid) AS adsrc,dsc.description,t.typbasetype,t.typtype " +
        " FROM pg_catalog.pg_namespace n " +
        " JOIN pg_catalog.pg_class c ON (c.relnamespace = n.oid) " +
        " JOIN pg_catalog.pg_attribute a ON (a.attrelid=c.oid) " +
        " JOIN pg_catalog.pg_type t ON (a.atttypid = t.oid) " +
        " LEFT JOIN pg_catalog.pg_attrdef def ON (a.attrelid=def.adrelid AND a.attnum = def.adnum) " +
        " LEFT JOIN pg_catalog.pg_description dsc ON (c.oid=dsc.objoid AND a.attnum = dsc.objsubid) " +
        " LEFT JOIN pg_catalog.pg_class dc ON (dc.oid=dsc.classoid AND dc.relname='pg_class') " +
        " LEFT JOIN pg_catalog.pg_namespace dn ON (dc.relnamespace=dn.oid AND dn.nspname='pg_catalog') " +
        " WHERE c.relkind in ('r','p','v','f','m') and a.attnum > 0 AND NOT a.attisdropped "
    )

    if (schemaPattern != null) {
      sql.append(" AND n.nspname LIKE ?")
      args.add(schemaPattern)
    }
    if (tableNamePattern != null) {
      sql.append(" AND c.relname LIKE ?")
      args.add(tableNamePattern)
    }
    if (connection.haveMinimumServerVersion(ServerVersion.v8_4)) {
      sql.append(") c WHERE true ")
    }
    if (columnNamePattern != null) {
      sql.append(" AND attname LIKE ?")
      args.add(columnNamePattern)
    }
    sql.append(" ORDER BY nspname,c.relname,attnum ")

    val stmt: PreparedStatement = prepareMetaDataStatement(sql.toString(), args)
    val rs: ResultSet = stmt.executeQuery()
    while (rs.next()) {
      val tuple = new Array[Array[Byte] | Null](numberOfFields)
      val typeOid: Int = rs.getLong("atttypid").toInt
      val typeMod: Int = rs.getInt("atttypmod")

      tuple(0) = currentCatalog.getBytes(Charset.defaultCharset()) // Catalog (database) name
      tuple(1) = rs.getBytes("nspname") // Schema name
      tuple(2) = rs.getBytes("relname") // Table name
      tuple(3) = rs.getBytes("attname") // Column name

      val typtype: String | Null = rs.getString("typtype")
      var sqlType: Int = 0
      if ("c".equals(typtype)) {
        sqlType = Types.STRUCT
      } else if ("d".equals(typtype)) {
        sqlType = Types.DISTINCT
      } else if ("e".equals(typtype)) {
        sqlType = Types.VARCHAR
      } else {
        sqlType = connection.getTypeInfo().getSQLType(typeOid)
      }

      tuple(4) = connection.encodeString(Integer.toString(sqlType))
      val pgType: String | Null = connection.getTypeInfo().getPGType(typeOid)
      tuple(5) = connection.encodeString(pgType) // Type name
      tuple(7) = null // Buffer length

      val defval: String | Null = rs.getString("adsrc")

      if (defval != null && defval.contains("nextval(")) {
        if ("int4".equals(pgType)) {
          tuple(5) = connection.encodeString("serial") // Type name == serial
        } else if ("int8".equals(pgType)) {
          tuple(5) = connection.encodeString("bigserial") // Type name == bigserial
        } else if ("int2".equals(pgType) && connection.haveMinimumServerVersion(ServerVersion.v9_2)) {
          tuple(5) = connection.encodeString("smallserial") // Type name == smallserial
        }
      }
      val identity: String | Null = rs.getString("attidentity")

      val generated: String | Null = rs.getString("attgenerated")

      val baseTypeOid: Int = rs.getLong("typbasetype").toInt

      var decimalDigits: Int = 0
      var columnSize: Int = 0

      /* this is really a DOMAIN type not sure where DISTINCT came from */
      if (sqlType == Types.DISTINCT) {
        /*
        From the docs if typtypmod is -1
         */
        val typtypmod: Int = rs.getInt("typtypmod")
        decimalDigits = connection.getTypeInfo().getScale(baseTypeOid, typeMod)
        /*
        From the postgres docs:
        Domains use typtypmod to record the typmod to be applied to their
        base type (-1 if base type does not use a typmod). -1 if this type is not a domain.
        if it is -1 then get the precision from the basetype. This doesn't help if the basetype is
        a domain, but for actual types this will return the correct value.
         */
        if (typtypmod == -1) {
          columnSize = connection.getTypeInfo().getPrecision(baseTypeOid, typeMod)
        } else if (baseTypeOid == Oid.NUMERIC) {
          decimalDigits = connection.getTypeInfo().getScale(baseTypeOid, typtypmod)
          columnSize = connection.getTypeInfo().getPrecision(baseTypeOid, typtypmod)
        } else {
          columnSize = typtypmod
        }
      } else {
        decimalDigits = connection.getTypeInfo().getScale(typeOid, typeMod)
        columnSize = connection.getTypeInfo().getPrecision(typeOid, typeMod)
        if (sqlType != Types.NUMERIC && columnSize == 0) {
          columnSize = connection.getTypeInfo().getDisplaySize(typeOid, typeMod)
        }
      }
      tuple(6) = connection.encodeString(Integer.toString(columnSize))
      // Give null for an unset scale on Decimal and Numeric columns
      if (((sqlType == Types.NUMERIC) || (sqlType == Types.DECIMAL)) && (typeMod == -1)) {
        tuple(8) = null
      } else {
        tuple(8) = connection.encodeString(Integer.toString(decimalDigits))
      }

      // Everything is base 10 unless we override later.
      tuple(9) = connection.encodeString("10")

      if ("bit".equals(pgType) || "varbit".equals(pgType)) {
        tuple(9) = connection.encodeString("2")
      }

      tuple(10) = connection.encodeString(
        Integer.toString(
          if (rs.getBoolean("attnotnull")) DatabaseMetaData.columnNoNulls
          else DatabaseMetaData.columnNullable
        )
      ) // Nullable
      tuple(11) = rs.getBytes("description") // Description (if any)
      tuple(12) = rs.getBytes("adsrc") // Column default
      tuple(13) = null // sql data type (unused)
      tuple(14) = null // sql datetime sub (unused)
      tuple(15) = tuple(6) // char octet length
      tuple(16) = connection.encodeString(String.valueOf(rs.getInt("attnum"))) // ordinal position
      // Is nullable
      tuple(17) = connection.encodeString(if (rs.getBoolean("attnotnull")) "NO" else "YES")

      tuple(18) = null // SCOPE_CATLOG
      tuple(19) = null // SCOPE_SCHEMA
      tuple(20) = null // SCOPE_TABLE
      tuple(21) =
        if (baseTypeOid == 0) // SOURCE_DATA_TYPE
          null
        else
          connection.encodeString(Integer.toString(connection.getTypeInfo().getSQLType(baseTypeOid)))

      var autoinc: String = "NO"
      if (defval != null && defval.contains("nextval(") || identity != null) {
        autoinc = "YES"
      }
      tuple(22) = connection.encodeString(autoinc) // IS_AUTOINCREMENT

      var generatedcolumn: String = "NO"
      if (generated != null) {
        generatedcolumn = "YES"
      }
      tuple(23) = connection.encodeString(generatedcolumn) // IS_GENERATEDCOLUMN

      v.add(new Tuple(tuple))
    }
    rs.close()
    stmt.close()

    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def getColumnPrivileges(
      catalog: String | Null,
      schema: String | Null,
      table: String,
      columnNamePattern: String | Null
  ): ResultSet = {
    val currentCatalog: String = connection.getCatalog()
    val f = new Array[Field](8)
    val v: List[Tuple] = new ArrayList[Tuple]()

    f(0) = new Field("TABLE_CAT", Oid.VARCHAR)
    f(1) = new Field("TABLE_SCHEM", Oid.VARCHAR)
    f(2) = new Field("TABLE_NAME", Oid.VARCHAR)
    f(3) = new Field("COLUMN_NAME", Oid.VARCHAR)
    f(4) = new Field("GRANTOR", Oid.VARCHAR)
    f(5) = new Field("GRANTEE", Oid.VARCHAR)
    f(6) = new Field("PRIVILEGE", Oid.VARCHAR)
    f(7) = new Field("IS_GRANTABLE", Oid.VARCHAR)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }

    val sql = new StringBuilder(
      "SELECT current_database() AS current_database, n.nspname,c.relname,r.rolname,c.relacl, " +
        (if (connection.haveMinimumServerVersion(ServerVersion.v8_4)) "a.attacl, " else "") +
        " a.attname " +
        " FROM pg_catalog.pg_namespace n, pg_catalog.pg_class c, " +
        " pg_catalog.pg_roles r, pg_catalog.pg_attribute a " +
        " WHERE c.relnamespace = n.oid " +
        " AND c.relowner = r.oid " +
        " AND c.oid = a.attrelid " +
        " AND c.relkind = 'r' " +
        " AND a.attnum > 0 AND NOT a.attisdropped "
    )

    val args: List[String] = new ArrayList[String]()
    if (schema != null) {
      sql.append(" AND n.nspname = ?")
      args.add(schema)
    }
    if (table != null) {
      sql.append(" AND c.relname = ?")
      args.add(table)
    }
    if (columnNamePattern != null) {
      sql.append(" AND a.attname LIKE ?")
      args.add(columnNamePattern)
    }
    sql.append(" ORDER BY attname ")

    val stmt: PreparedStatement = prepareMetaDataStatement(sql.toString(), args)
    val rs: ResultSet = stmt.executeQuery()
    val catalogName: Array[Byte] = currentCatalog.getBytes(Charset.defaultCharset())
    while (rs.next()) {
      val schemaName: Array[Byte] = rs.getBytes("nspname")
      val tableName: Array[Byte] = rs.getBytes("relname")
      val column: Array[Byte] = rs.getBytes("attname")
      val owner: String = castNonNull(rs.getString("rolname"))
      val relAcl: String | Null = rs.getString("relacl")

      // For instance: SELECT -> user1 -> list of [grantor, grantable]
      val permissions: Map[String, Map[String, List[Array[String | Null]]]] = parseACL(relAcl, owner)

      if (connection.haveMinimumServerVersion(ServerVersion.v8_4)) {
        val acl: String | Null = rs.getString("attacl")
        val relPermissions: Map[String, Map[String, List[Array[String | Null]]]] = parseACL(acl, owner)
        permissions.putAll(relPermissions)
      }
      val permNames: Array[String] = permissions.keySet().toArray(new Array[String](0))
      Arrays.sort(permNames.asInstanceOf[Array[Object]])
      for (permName <- permNames) {
        val privilege: Array[Byte] | Null = connection.encodeString(permName)
        val grantees: Map[String, List[Array[String | Null]]] = permissions.get(permName)
        val granteesIt: Iterator[Map.Entry[String, List[Array[String | Null]]]] =
          grantees.entrySet().iterator()
        while (granteesIt.hasNext()) {
          val userToGrantable: Map.Entry[String, List[Array[String | Null]]] = granteesIt.next()
          val grantor: List[Array[String | Null]] = userToGrantable.getValue()
          val grantee: String = userToGrantable.getKey()
          val grantorIt: Iterator[Array[String | Null]] = grantor.iterator()
          while (grantorIt.hasNext()) {
            val grants: Array[String | Null] = grantorIt.next()
            val grantable: String | Null = if (owner.equals(grantee)) "YES" else grants(1)
            val tuple = new Array[Array[Byte] | Null](8)
            tuple(0) = catalogName
            tuple(1) = schemaName
            tuple(2) = tableName
            tuple(3) = column
            tuple(4) = connection.encodeString(grants(0))
            tuple(5) = connection.encodeString(grantee)
            tuple(6) = privilege
            tuple(7) = connection.encodeString(grantable)
            v.add(new Tuple(tuple))
          }
        }
      }
    }
    rs.close()
    stmt.close()

    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def getTablePrivileges(
      catalog: String | Null,
      schemaPattern: String | Null,
      tableNamePattern: String | Null
  ): ResultSet = {
    val currentCatalog: String = connection.getCatalog()
    val f = new Array[Field](7)
    val v: List[Tuple] = new ArrayList[Tuple]()

    f(0) = new Field("TABLE_CAT", Oid.VARCHAR)
    f(1) = new Field("TABLE_SCHEM", Oid.VARCHAR)
    f(2) = new Field("TABLE_NAME", Oid.VARCHAR)
    f(3) = new Field("GRANTOR", Oid.VARCHAR)
    f(4) = new Field("GRANTEE", Oid.VARCHAR)
    f(5) = new Field("PRIVILEGE", Oid.VARCHAR)
    f(6) = new Field("IS_GRANTABLE", Oid.VARCHAR)
    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }
    // r = ordinary table, p = partitioned table, v = view, m = materialized view, f = foreign table
    val sql = new StringBuilder(
      "SELECT current_database() AS current_database, n.nspname,c.relname,r.rolname,c.relacl " +
        " FROM pg_catalog.pg_namespace n, pg_catalog.pg_class c, pg_catalog.pg_roles r " +
        " WHERE c.relnamespace = n.oid " +
        " AND c.relowner = r.oid " +
        " AND c.relkind IN ('r','p','v','m','f') "
    )

    val args: List[String] = new ArrayList[String]()
    if (schemaPattern != null) {
      sql.append(" AND n.nspname LIKE ?")
      args.add(schemaPattern)
    }

    if (tableNamePattern != null) {
      sql.append(" AND c.relname LIKE ?")
      args.add(tableNamePattern)
    }
    sql.append(" ORDER BY nspname, relname ")

    val stmt: PreparedStatement = prepareMetaDataStatement(sql.toString(), args)
    val rs: ResultSet = stmt.executeQuery()
    val catalogName: Array[Byte] = currentCatalog.getBytes(Charset.defaultCharset())
    while (rs.next()) {
      val schema: Array[Byte] = rs.getBytes("nspname")
      val table: Array[Byte] = rs.getBytes("relname")
      val owner: String = castNonNull(rs.getString("rolname"))
      val acl: String | Null = rs.getString("relacl")
      val permissions: Map[String, Map[String, List[Array[String | Null]]]] = parseACL(acl, owner)
      val permNames: Array[String] = permissions.keySet().toArray(new Array[String](0))
      Arrays.sort(permNames.asInstanceOf[Array[Object]])
      for (permName <- permNames) {
        val privilege: Array[Byte] | Null = connection.encodeString(permName)
        val grantees: Map[String, List[Array[String | Null]]] = permissions.get(permName)
        val granteesIt: Iterator[Map.Entry[String, List[Array[String | Null]]]] =
          grantees.entrySet().iterator()
        while (granteesIt.hasNext()) {
          val userToGrantable: Map.Entry[String, List[Array[String | Null]]] = granteesIt.next()
          val grants: List[Array[String | Null]] = userToGrantable.getValue()
          val granteeUser: String = userToGrantable.getKey()
          val grantsIt: Iterator[Array[String | Null]] = grants.iterator()
          while (grantsIt.hasNext()) {
            val grantTuple: Array[String | Null] = grantsIt.next()
            // report the owner as grantor if it's missing
            val grantor: String | Null = if (grantTuple(0) == null) owner else grantTuple(0)
            // owner always has grant privileges
            val grantable: String | Null = if (owner.equals(granteeUser)) "YES" else grantTuple(1)
            val tuple = new Array[Array[Byte] | Null](7)
            tuple(0) = catalogName
            tuple(1) = schema
            tuple(2) = table
            tuple(3) = connection.encodeString(grantor)
            tuple(4) = connection.encodeString(granteeUser)
            tuple(5) = privilege
            tuple(6) = connection.encodeString(grantable)
            v.add(new Tuple(tuple))
          }
        }
      }
    }
    rs.close()
    stmt.close()

    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  /** Take the a String representing an array of ACLs and return a Map mapping the SQL permission
    * name to a List of usernames who have that permission.
    * For instance: {@code SELECT -> user1 -> list of [grantor, grantable]}
    *
    * @param aclArray ACL array
    * @param owner owner
    * @return a Map mapping the SQL permission name
    */
  def parseACL(
      aclArray: String | Null,
      owner: String
  ): Map[String, Map[String, List[Array[String | Null]]]] = {
    var aclArrayVar: String | Null = aclArray
    if (aclArrayVar == null) {
      // arwdxt -- 8.2 Removed the separate RULE permission
      // arwdDxt -- 8.4 Added a separate TRUNCATE permission
      val perms: String =
        if (connection.haveMinimumServerVersion(ServerVersion.v8_4)) "arwdDxt" else "arwdxt"

      aclArrayVar = "{" + owner + "=" + perms + "/" + owner + "}"
    }

    val acls: List[String] = PgDatabaseMetaData.parseACLArray(aclArrayVar)
    val privileges: Map[String, Map[String, List[Array[String | Null]]]] =
      new HashMap[String, Map[String, List[Array[String | Null]]]]()
    val aclsIt: Iterator[String] = acls.iterator()
    while (aclsIt.hasNext()) {
      val acl: String = aclsIt.next()
      PgDatabaseMetaData.addACLPrivileges(acl, privileges)
    }
    privileges
  }

  @throws[SQLException]
  override def getBestRowIdentifier(
      catalog: String | Null,
      schema: String | Null,
      table: String,
      scope: Int,
      nullable: Boolean
  ): ResultSet = {
    val currentCatalog: String = connection.getCatalog()
    val f = new Array[Field](8)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("SCOPE", Oid.INT2)
    f(1) = new Field("COLUMN_NAME", Oid.VARCHAR)
    f(2) = new Field("DATA_TYPE", Oid.INT2)
    f(3) = new Field("TYPE_NAME", Oid.VARCHAR)
    f(4) = new Field("COLUMN_SIZE", Oid.INT4)
    f(5) = new Field("BUFFER_LENGTH", Oid.INT4)
    f(6) = new Field("DECIMAL_DIGITS", Oid.INT2)
    f(7) = new Field("PSEUDO_COLUMN", Oid.INT2)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }

    /*
     * At the moment this simply returns a table's primary key, if there is one. I believe other
     * unique indexes, ctid, and oid should also be considered. -KJ
     */
    val sql = new StringBuilder(
      // language=sql
      "SELECT a.attname, a.atttypid, atttypmod " +
        "FROM pg_catalog.pg_class ct " +
        "  JOIN pg_catalog.pg_attribute a ON (ct.oid = a.attrelid) " +
        "  JOIN pg_catalog.pg_namespace n ON (ct.relnamespace = n.oid) " +
        "  JOIN (SELECT i.indexrelid, i.indrelid, i.indisprimary, " +
        "             information_schema._pg_expandarray(i.indkey) AS keys " +
        "        FROM pg_catalog.pg_index i) i " +
        "    ON (a.attnum = (i.keys).x AND a.attrelid = i.indrelid) " +
        "WHERE true "
    )
    val args: List[String] = new ArrayList[String](2)
    if (schema != null) {
      sql.append(" AND n.nspname = ?")
      args.add(schema)
    }

    sql.append(
      " AND ct.relname = ?" +
        " AND i.indisprimary " +
        " ORDER BY a.attnum "
    )
    args.add(table)

    val stmt: PreparedStatement = prepareMetaDataStatement(sql.toString(), args)
    val rs: ResultSet = stmt.executeQuery()
    while (rs.next()) {
      val tuple = new Array[Array[Byte] | Null](8)
      val typeOid: Int = rs.getLong("atttypid").toInt
      val sqlType: Int = connection.getTypeInfo().getSQLType(typeOid)
      val typeMod: Int = rs.getInt("atttypmod")
      val decimalDigits: Int = connection.getTypeInfo().getScale(typeOid, typeMod)
      var columnSize: Int = connection.getTypeInfo().getPrecision(typeOid, typeMod)
      if (sqlType != Types.NUMERIC && columnSize == 0) {
        columnSize = connection.getTypeInfo().getDisplaySize(typeOid, typeMod)
      }
      tuple(0) = connection.encodeString(Integer.toString(scope))
      tuple(1) = rs.getBytes("attname")
      tuple(2) =
        connection.encodeString(Integer.toString(sqlType))
      tuple(3) = connection.encodeString(connection.getTypeInfo().getPGType(typeOid))
      tuple(4) = connection.encodeString(Integer.toString(columnSize))
      tuple(5) = null // unused
      tuple(6) = connection.encodeString(Integer.toString(decimalDigits))
      tuple(7) =
        connection.encodeString(Integer.toString(DatabaseMetaData.bestRowNotPseudo))
      v.add(new Tuple(tuple))
    }
    rs.close()
    stmt.close()

    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def getVersionColumns(
      catalog: String | Null,
      schema: String | Null,
      table: String
  ): ResultSet = {
    val currentCatalog: String = connection.getCatalog()
    val f = new Array[Field](8)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("SCOPE", Oid.INT2)
    f(1) = new Field("COLUMN_NAME", Oid.VARCHAR)
    f(2) = new Field("DATA_TYPE", Oid.INT2)
    f(3) = new Field("TYPE_NAME", Oid.VARCHAR)
    f(4) = new Field("COLUMN_SIZE", Oid.INT4)
    f(5) = new Field("BUFFER_LENGTH", Oid.INT4)
    f(6) = new Field("DECIMAL_DIGITS", Oid.INT2)
    f(7) = new Field("PSEUDO_COLUMN", Oid.INT2)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }
    val tuple = new Array[Array[Byte] | Null](8)

    /*
     * Postgresql does not have any column types that are automatically updated like some databases'
     * timestamp type. We can't tell what rules or triggers might be doing, so we are left with the
     * system columns that change on an update. An update may change all of the following system
     * columns: ctid, xmax, xmin, cmax, and cmin. Depending on if we are in a transaction and
     * whether we roll it back or not the only guaranteed change is to ctid. -KJ
     */

    tuple(0) = null
    tuple(1) = connection.encodeString("ctid")
    tuple(2) =
      connection.encodeString(Integer.toString(connection.getTypeInfo().getSQLType("tid")))
    tuple(3) = connection.encodeString("tid")
    tuple(4) = null
    tuple(5) = null
    tuple(6) = null
    tuple(7) =
      connection.encodeString(Integer.toString(DatabaseMetaData.versionColumnPseudo))
    v.add(new Tuple(tuple))

    /*
     * Perhaps we should check that the given catalog.schema.table actually exists. -KJ
     */
    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def getPrimaryKeys(catalog: String | Null, schema: String | Null, table: String): ResultSet = {

    val currentCatalog: String = connection.getCatalog()
    val f = new Array[Field](6)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("TABLE_CAT", Oid.VARCHAR)
    f(1) = new Field("TABLE_SCHEM", Oid.VARCHAR)
    f(2) = new Field("TABLE_NAME", Oid.VARCHAR)
    f(3) = new Field("COLUMN_NAME", Oid.VARCHAR)
    f(4) = new Field("KEY_SEQ", Oid.INT4)
    f(5) = new Field("PK_NAME", Oid.VARCHAR)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }
    // Version 11 added "include columns" in index hence we need to filter only the key attributes
    // when returning primary keys.
    val keyCountColumn: String =
      if (connection.haveMinimumServerVersion(ServerVersion.v11)) "i.indnkeyatts" else "i.indnatts"

    val sql = new StringBuilder()
    sql.append(
      // language=sql
      "SELECT " +
        "       result.TABLE_CAT AS \"TABLE_CAT\", " +
        "       result.TABLE_SCHEM AS \"TABLE_SCHEM\", " +
        "       result.TABLE_NAME AS \"TABLE_NAME\", " +
        "       result.COLUMN_NAME AS \"COLUMN_NAME\", " +
        "       result.KEY_SEQ AS \"KEY_SEQ\", " +
        "       result.PK_NAME AS \"PK_NAME\"" +
        "FROM " +
        "     ("
    )
    sql.append(
      // language=sql
      "SELECT current_database() AS TABLE_CAT, n.nspname AS TABLE_SCHEM, " +
        "  ct.relname AS TABLE_NAME, a.attname AS COLUMN_NAME, " +
        "  (information_schema._pg_expandarray(i.indkey)).n AS KEY_SEQ, ci.relname AS PK_NAME, " +
        "  information_schema._pg_expandarray(i.indkey) AS KEYS, a.attnum AS A_ATTNUM, " +
        keyCountColumn + " as KEY_COUNT " +
        "FROM pg_catalog.pg_class ct " +
        "  JOIN pg_catalog.pg_attribute a ON (ct.oid = a.attrelid) " +
        "  JOIN pg_catalog.pg_namespace n ON (ct.relnamespace = n.oid) " +
        "  JOIN pg_catalog.pg_index i ON ( a.attrelid = i.indrelid) " +
        "  JOIN pg_catalog.pg_class ci ON (ci.oid = i.indexrelid) " +
        "WHERE true "
    )

    val args: List[String] = new ArrayList[String](2)
    if (schema != null) {
      sql.append(" AND n.nspname = ?")
      args.add(schema)
    }

    if (table != null) {
      sql.append(" AND ct.relname = ?")
      args.add(table)
    }

    sql.append(" AND i.indisprimary ")
    sql.append(
      " ) result" +
        " where " +
        " result.A_ATTNUM = (result.KEYS).x AND result.KEY_SEQ <= KEY_COUNT "
    )
    sql.append(" ORDER BY result.table_name, result.pk_name, result.key_seq")

    executeMetadataStatement(sql.toString(), args)
  }

  /*
  This is for internal use only to see if a resultset is updateable.
  Unique keys can also be used so we add them to the query.
   */
  @throws[SQLException]
  protected[jdbc] def getPrimaryUniqueKeys(
      catalog: String | Null,
      schema: String | Null,
      table: String
  ): ResultSet = {

    val sql = new StringBuilder()
    sql.append(
      // language=sql
      "SELECT " +
        "       result.TABLE_CAT AS \"TABLE_CAT\", " +
        "       result.TABLE_SCHEM AS \"TABLE_SCHEM\", " +
        "       result.TABLE_NAME AS \"TABLE_NAME\", " +
        "       result.COLUMN_NAME AS \"COLUMN_NAME\", " +
        "       result.KEY_SEQ AS \"KEY_SEQ\", " +
        "       result.PK_NAME AS \"PK_NAME\", " +
        "       result.IS_NOT_NULL AS \"IS_NOT_NULL\"" +
        "FROM " +
        "     ("
    )
    sql.append(
      // language=sql
      "SELECT NULL AS TABLE_CAT, n.nspname AS TABLE_SCHEM, " +
        "  ct.relname AS TABLE_NAME, a.attname AS COLUMN_NAME, " +
        "  (information_schema._pg_expandarray(i.indkey)).n AS KEY_SEQ, ci.relname AS PK_NAME, " +
        "  information_schema._pg_expandarray(i.indkey) AS KEYS, a.attnum AS A_ATTNUM, " +
        "  a.attnotnull AS IS_NOT_NULL " +
        "FROM pg_catalog.pg_class ct " +
        "  JOIN pg_catalog.pg_attribute a ON (ct.oid = a.attrelid) " +
        "  JOIN pg_catalog.pg_namespace n ON (ct.relnamespace = n.oid) " +
        "  JOIN pg_catalog.pg_index i ON ( a.attrelid = i.indrelid) " +
        "  JOIN pg_catalog.pg_class ci ON (ci.oid = i.indexrelid) " +
        // primary as well as unique keys can be used to uniquely identify a row to update
        "WHERE (i.indisprimary OR ( " +
        "    i.indisunique " +
        "    AND i.indisvalid " +
        // partial indexes are not allowed - indpred will not be null if this is a partial index
        "    AND i.indpred IS NULL " +
        // indexes with expressions are not allowed
        "    AND i.indexprs IS NULL " +
        "  )) "
    )

    val args: List[String] = new ArrayList[String](2)
    if (schema != null && !schema.isEmpty()) {
      sql.append(" AND n.nspname = ?")
      args.add(schema)
    }

    if (table != null && !table.isEmpty()) {
      sql.append(" AND ct.relname = ?")
      args.add(table)
    }

    sql.append(
      " ) result" +
        " where " +
        " result.A_ATTNUM = (result.KEYS).x "
    )
    sql.append(" ORDER BY result.table_name, result.pk_name, result.key_seq")

    executeMetadataStatement(sql.toString(), args)
  }

  /** @param primaryCatalog primary catalog
    * @param primarySchema primary schema
    * @param primaryTable if provided will get the keys exported by this table
    * @param foreignCatalog foreign catalog
    * @param foreignSchema foreign schema
    * @param foreignTable if provided will get the keys imported by this table
    * @return ResultSet
    * @throws SQLException if something wrong happens
    */
  @throws[SQLException]
  protected[jdbc] def getImportedExportedKeys(
      primaryCatalog: String | Null,
      primarySchema: String | Null,
      primaryTable: String | Null,
      foreignCatalog: String | Null,
      foreignSchema: String | Null,
      foreignTable: String | Null
  ): ResultSet = {

    val f = new Array[Field](14)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("PKTABLE_CAT", Oid.VARCHAR)
    f(1) = new Field("PKTABLE_SCHEM", Oid.VARCHAR)
    f(2) = new Field("PKTABLE_NAME", Oid.VARCHAR)
    f(3) = new Field("PKCOLUMN_NAME", Oid.VARCHAR)
    f(4) = new Field("FKTABLE_CAT", Oid.VARCHAR)
    f(5) = new Field("FKTABLE_SCHEM", Oid.VARCHAR)
    f(6) = new Field("FKTABLE_NAME", Oid.VARCHAR)
    f(7) = new Field("FKCOLUMN_NAME", Oid.VARCHAR)
    f(8) = new Field("KEY_SEQ", Oid.INT2)
    f(9) = new Field("UPDATE_RULE", Oid.INT2)
    f(10) = new Field("DELETE_RULE", Oid.INT2)
    f(11) = new Field("FK_NAME", Oid.VARCHAR)
    f(12) = new Field("PK_NAME", Oid.VARCHAR)
    f(13) = new Field("DEFERRABILITY", Oid.INT2)

    if (primaryCatalog != null && !primaryCatalog.equals(connection.getCatalog()) ||
      foreignCatalog != null && !foreignCatalog.equals(connection.getCatalog())) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }
    /*
     * The addition of the pg_constraint in 7.3 table should have really helped us out here, but it
     * comes up just a bit short. - The conkey, confkey columns aren't really useful without
     * contrib/array unless we want to issues separate queries. - Unique indexes that can support
     * foreign keys are not necessarily added to pg_constraint. Also multiple unique indexes
     * covering the same keys can be created which make it difficult to determine the PK_NAME field.
     */

    val sql = new StringBuilder(
      // language=sql
      "SELECT current_database() AS \"PKTABLE_CAT\", pkn.nspname AS \"PKTABLE_SCHEM\", pkc.relname AS \"PKTABLE_NAME\", pka.attname AS \"PKCOLUMN_NAME\", " +
        "current_database() AS \"FKTABLE_CAT\", fkn.nspname AS \"FKTABLE_SCHEM\", fkc.relname AS \"FKTABLE_NAME\", fka.attname AS \"FKCOLUMN_NAME\", " +
        "pos.n AS \"KEY_SEQ\", " +
        "CASE con.confupdtype " +
        " WHEN 'c' THEN " + DatabaseMetaData.importedKeyCascade +
        " WHEN 'n' THEN " + DatabaseMetaData.importedKeySetNull +
        " WHEN 'd' THEN " + DatabaseMetaData.importedKeySetDefault +
        " WHEN 'r' THEN " + DatabaseMetaData.importedKeyRestrict +
        " WHEN 'p' THEN " + DatabaseMetaData.importedKeyRestrict +
        " WHEN 'a' THEN " + DatabaseMetaData.importedKeyNoAction +
        " ELSE NULL END AS \"UPDATE_RULE\", " +
        "CASE con.confdeltype " +
        " WHEN 'c' THEN " + DatabaseMetaData.importedKeyCascade +
        " WHEN 'n' THEN " + DatabaseMetaData.importedKeySetNull +
        " WHEN 'd' THEN " + DatabaseMetaData.importedKeySetDefault +
        " WHEN 'r' THEN " + DatabaseMetaData.importedKeyRestrict +
        " WHEN 'p' THEN " + DatabaseMetaData.importedKeyRestrict +
        " WHEN 'a' THEN " + DatabaseMetaData.importedKeyNoAction +
        " ELSE NULL END AS \"DELETE_RULE\", " +
        "con.conname AS \"FK_NAME\", pkic.relname AS \"PK_NAME\", " +
        "CASE " +
        " WHEN con.condeferrable AND con.condeferred THEN " +
        DatabaseMetaData.importedKeyInitiallyDeferred +
        " WHEN con.condeferrable THEN " + DatabaseMetaData.importedKeyInitiallyImmediate +
        " ELSE " + DatabaseMetaData.importedKeyNotDeferrable +
        " END AS \"DEFERRABILITY\" " +
        " FROM " +
        " pg_catalog.pg_namespace pkn, pg_catalog.pg_class pkc, pg_catalog.pg_attribute pka, " +
        " pg_catalog.pg_namespace fkn, pg_catalog.pg_class fkc, pg_catalog.pg_attribute fka, " +
        " pg_catalog.pg_constraint con, " +
        " pg_catalog.generate_series(1, " + getMaxIndexKeys() + ") pos(n), " +
        " pg_catalog.pg_class pkic"
    )
    // Starting in Postgres 9.0, pg_constraint was augmented with the conindid column, which
    // contains the oid of the index supporting the constraint. This makes it unnecessary to do a
    // further join on pg_depend.
    if (!connection.haveMinimumServerVersion(ServerVersion.v9_0)) {
      sql.append(", pg_catalog.pg_depend dep ")
    }
    sql.append(
      // language=sql
      " WHERE pkn.oid = pkc.relnamespace AND pkc.oid = pka.attrelid AND pka.attnum = con.confkey[pos.n] AND con.confrelid = pkc.oid " +
        " AND fkn.oid = fkc.relnamespace AND fkc.oid = fka.attrelid AND fka.attnum = con.conkey[pos.n] AND con.conrelid = fkc.oid " +
        " AND con.contype = 'f' "
    )
    /*
    In version 11 we added Partitioned indexes indicated by relkind = 'I'
    I could have done this using lower(relkind) = 'i' but chose to be explicit
    for clarity
     */
    val args: List[String] = new ArrayList[String]()
    if (!connection.haveMinimumServerVersion(ServerVersion.v11)) {
      sql.append("AND pkic.relkind = 'i' ")
    } else {
      sql.append("AND (pkic.relkind = 'i' OR pkic.relkind = 'I')")
    }

    if (!connection.haveMinimumServerVersion(ServerVersion.v9_0)) {
      sql.append(
        " AND con.oid = dep.objid AND pkic.oid = dep.refobjid AND dep.classid = 'pg_constraint'::regclass::oid AND dep.refclassid = 'pg_class'::regclass::oid "
      )
    } else {
      sql.append(" AND pkic.oid = con.conindid ")
    }

    if (primarySchema != null) {
      sql.append(" AND pkn.nspname = ?")
      args.add(primarySchema)
    }
    if (foreignSchema != null) {
      sql.append(" AND fkn.nspname = ?")
      args.add(foreignSchema)
    }
    if (primaryTable != null) {
      sql.append(" AND pkc.relname = ?")
      args.add(primaryTable)
    }
    if (foreignTable != null) {
      sql.append(" AND fkc.relname = ?")
      args.add(foreignTable)
    }

    if (primaryTable != null) {
      sql.append(" ORDER BY fkn.nspname,fkc.relname,con.conname,pos.n")
    } else {
      sql.append(" ORDER BY pkn.nspname,pkc.relname, con.conname,pos.n")
    }
    executeMetadataStatement(sql.toString(), args)
  }

  @throws[SQLException]
  override def getImportedKeys(catalog: String | Null, schema: String | Null, table: String): ResultSet = {
    getImportedExportedKeys(null, null, null, catalog, schema, table)
  }

  @throws[SQLException]
  override def getExportedKeys(catalog: String | Null, schema: String | Null, table: String): ResultSet = {
    getImportedExportedKeys(catalog, schema, table, null, null, null)
  }

  @throws[SQLException]
  override def getCrossReference(
      primaryCatalog: String | Null,
      primarySchema: String | Null,
      primaryTable: String,
      foreignCatalog: String | Null,
      foreignSchema: String | Null,
      foreignTable: String
  ): ResultSet = {
    getImportedExportedKeys(
      primaryCatalog,
      primarySchema,
      primaryTable,
      foreignCatalog,
      foreignSchema,
      foreignTable
    )
  }

  @throws[SQLException]
  override def getTypeInfo(): ResultSet = {

    val f = new Array[Field](18)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("TYPE_NAME", Oid.VARCHAR)
    f(1) = new Field("DATA_TYPE", Oid.INT2)
    f(2) = new Field("PRECISION", Oid.INT4)
    f(3) = new Field("LITERAL_PREFIX", Oid.VARCHAR)
    f(4) = new Field("LITERAL_SUFFIX", Oid.VARCHAR)
    f(5) = new Field("CREATE_PARAMS", Oid.VARCHAR)
    f(6) = new Field("NULLABLE", Oid.INT2)
    f(7) = new Field("CASE_SENSITIVE", Oid.BOOL)
    f(8) = new Field("SEARCHABLE", Oid.INT2)
    f(9) = new Field("UNSIGNED_ATTRIBUTE", Oid.BOOL)
    f(10) = new Field("FIXED_PREC_SCALE", Oid.BOOL)
    f(11) = new Field("AUTO_INCREMENT", Oid.BOOL)
    f(12) = new Field("LOCAL_TYPE_NAME", Oid.VARCHAR)
    f(13) = new Field("MINIMUM_SCALE", Oid.INT2)
    f(14) = new Field("MAXIMUM_SCALE", Oid.INT2)
    f(15) = new Field("SQL_DATA_TYPE", Oid.INT4)
    f(16) = new Field("SQL_DATETIME_SUB", Oid.INT4)
    f(17) = new Field("NUM_PREC_RADIX", Oid.INT4)

    var sql: String = "SELECT t.typname,t.oid FROM pg_catalog.pg_type t" +
      " JOIN pg_catalog.pg_namespace n ON (t.typnamespace = n.oid) " +
      " WHERE n.nspname  != 'pg_toast'" +
      " AND " +
      " (t.typrelid = 0 OR (SELECT c.relkind = 'c' FROM pg_catalog.pg_class c WHERE c.oid = t.typrelid))"

    if (connection.getHideUnprivilegedObjects() && connection.haveMinimumServerVersion(ServerVersion.v9_2)) {
      sql += " AND has_type_privilege(t.oid, 'USAGE')"
    }

    val stmt: Statement = connection.createStatement()
    val rs: ResultSet = stmt.executeQuery(sql)
    // cache some results, this will keep memory usage down, and speed
    // things up a little.
    val bZero: Array[Byte] | Null = connection.encodeString("0")
    val b10: Array[Byte] | Null = connection.encodeString("10")
    val bf: Array[Byte] | Null = connection.encodeString("f")
    val bt: Array[Byte] | Null = connection.encodeString("t")
    val bliteral: Array[Byte] | Null = connection.encodeString("'")
    val bNullable: Array[Byte] | Null =
      connection.encodeString(Integer.toString(DatabaseMetaData.typeNullable))
    val bSearchable: Array[Byte] | Null =
      connection.encodeString(Integer.toString(DatabaseMetaData.typeSearchable))

    val ti: TypeInfo = connection.getTypeInfo()
    if (ti.isInstanceOf[TypeInfoCache]) {
      ti.asInstanceOf[TypeInfoCache].cacheSQLTypes()
    }

    while (rs.next()) {
      val tuple = new Array[Array[Byte] | Null](19)
      val typname: String = castNonNull(rs.getString(1))
      val typeOid: Int = rs.getLong(2).toInt

      tuple(0) = connection.encodeString(typname)
      val sqlType: Int = connection.getTypeInfo().getSQLType(typname)
      tuple(1) =
        connection.encodeString(Integer.toString(sqlType))

      /* this is just for sorting below, the result set never sees this */
      tuple(18) = BigInteger.valueOf(sqlType.toLong).toByteArray()

      tuple(2) = connection
        .encodeString(Integer.toString(connection.getTypeInfo().getMaximumPrecision(typeOid)))

      // Using requiresQuoting(oid) would might trigger select statements that might fail with NPE
      // if oid in question is being dropped.
      // requiresQuotingSqlType is not bulletproof, however, it solves the most visible NPE.
      if (connection.getTypeInfo().requiresQuotingSqlType(sqlType)) {
        tuple(3) = bliteral
        tuple(4) = bliteral
      }

      tuple(6) = bNullable // all types can be null
      tuple(7) = if (connection.getTypeInfo().isCaseSensitive(typeOid)) bt else bf
      tuple(8) = bSearchable // any thing can be used in the WHERE clause
      tuple(9) = if (connection.getTypeInfo().isSigned(typeOid)) bf else bt
      tuple(10) = bf // false for now - must handle money
      tuple(11) = bf // false - it isn't autoincrement
      tuple(13) = bZero // min scale is zero
      // only numeric can supports a scale.
      tuple(14) = if (typeOid == Oid.NUMERIC) connection.encodeString("1000") else bZero

      // 12 - LOCAL_TYPE_NAME is null
      // 15 & 16 are unused so we return null
      tuple(17) = b10 // everything is base 10
      v.add(new Tuple(tuple))

      // add pseudo-type serial, bigserial, smallserial
      if ("int4".equals(typname)) {
        val tuple1: Array[Array[Byte] | Null] = tuple.clone()

        tuple1(0) = connection.encodeString("serial")
        tuple1(11) = bt
        v.add(new Tuple(tuple1))
      } else if ("int8".equals(typname)) {
        val tuple1: Array[Array[Byte] | Null] = tuple.clone()

        tuple1(0) = connection.encodeString("bigserial")
        tuple1(11) = bt
        v.add(new Tuple(tuple1))
      } else if ("int2".equals(typname) && connection.haveMinimumServerVersion(ServerVersion.v9_2)) {
        val tuple1: Array[Array[Byte] | Null] = tuple.clone()

        tuple1(0) = connection.encodeString("smallserial")
        tuple1(11) = bt
        v.add(new Tuple(tuple1))
      }

    }
    rs.close()
    stmt.close()

    Collections.sort(
      v,
      new Comparator[Tuple]() {
        override def compare(o1: Tuple, o2: Tuple): Int = {
          val i1: Int = ByteConverter.bytesToInt(castNonNull(o1.get(18)))
          val i2: Int = ByteConverter.bytesToInt(castNonNull(o2.get(18)))
          if (i1 < i2) -1 else (if (i1 == i2) 0 else 1)
        }
      }
    )
    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def getIndexInfo(
      catalog: String | Null,
      schema: String | Null,
      tableName: String,
      unique: Boolean,
      approximate: Boolean
  ): ResultSet = {

    val currentCatalog: String = connection.getCatalog()
    val f = new Array[Field](14)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("TABLE_CAT", Oid.VARCHAR)
    f(1) = new Field("TABLE_SCHEM", Oid.VARCHAR)
    f(2) = new Field("TABLE_NAME", Oid.INT4)
    f(3) = new Field("NON_UNIQUE", Oid.BOOL)
    f(4) = new Field("INDEX_QUALIFIER", Oid.VARCHAR)
    f(5) = new Field("INDEX_NAME", Oid.VARCHAR)
    f(6) = new Field("TYPE", Oid.INT2)
    f(7) = new Field("ORDINAL_POSITION", Oid.INT2)
    f(8) = new Field("COLUMN_NAME", Oid.VARCHAR)
    f(9) = new Field("ASC_OR_DESC", Oid.VARCHAR)
    f(10) = new Field("CARDINALITY", Oid.INT8)
    f(11) = new Field("PAGES", Oid.INT8)
    f(12) = new Field("FILTER_CONDITION", Oid.VARCHAR)
    f(13) = new Field("REMARKS", Oid.VARCHAR)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }
    /*
     * This is a complicated function because we have three possible situations: <= 7.2 no schemas,
     * single column functional index 7.3 schemas, single column functional index >= 7.4 schemas,
     * multi-column expression index >= 8.3 supports ASC/DESC column info >= 9.0 no longer renames
     * index columns on a table column rename, so we must look at the table attribute names
     *
     * with the single column functional index we need an extra join to the table's pg_attribute
     * data to get the column the function operates on.
     */
    val sql = new StringBuilder()
    val args: List[String] = new ArrayList[String]()
    if (connection.haveMinimumServerVersion(ServerVersion.v8_3)) {
      sql.append(
        // language=sql
        "SELECT " +
          "    tmp.TABLE_CAT AS \"TABLE_CAT\", " +
          "    tmp.TABLE_SCHEM AS \"TABLE_SCHEM\", " +
          "    tmp.TABLE_NAME AS \"TABLE_NAME\", " +
          "    tmp.NON_UNIQUE AS \"NON_UNIQUE\", " +
          "    tmp.INDEX_QUALIFIER AS \"INDEX_QUALIFIER\", " +
          "    tmp.INDEX_NAME AS \"INDEX_NAME\", " +
          "    tmp.TYPE AS \"TYPE\", " +
          "    tmp.ORDINAL_POSITION AS \"ORDINAL_POSITION\", " +
          "    trim(both '\"' from pg_catalog.pg_get_indexdef(tmp.CI_OID, tmp.ORDINAL_POSITION, false)) AS \"COLUMN_NAME\", " +
          (if (connection.haveMinimumServerVersion(ServerVersion.v9_6))
             "  CASE tmp.AM_NAME " +
               "    WHEN 'btree' THEN CASE tmp.I_INDOPTION[tmp.ORDINAL_POSITION - 1] & 1::smallint " +
               "      WHEN 1 THEN 'D' " +
               "      ELSE 'A' " +
               "    END " +
               "    ELSE NULL " +
               "  END AS \"ASC_OR_DESC\", "
           else
             "  CASE tmp.AM_CANORDER " +
               "    WHEN true THEN CASE tmp.I_INDOPTION[tmp.ORDINAL_POSITION - 1] & 1::smallint " +
               "      WHEN 1 THEN 'D' " +
               "      ELSE 'A' " +
               "    END " +
               "    ELSE NULL " +
               "  END AS \"ASC_OR_DESC\", ") +
          "    tmp.CARDINALITY AS \"CARDINALITY\", " +
          "    tmp.PAGES AS \"PAGES\", " +
          "    tmp.FILTER_CONDITION AS \"FILTER_CONDITION\", " +
          "    tmp.REMARKS AS \"REMARKS\"" +
          "FROM ("
      )
      sql.append(
        // language=sql
        "SELECT current_database() AS TABLE_CAT, " +
          " n.nspname AS TABLE_SCHEM, " +
          "  ct.relname AS TABLE_NAME, NOT i.indisunique AS NON_UNIQUE, " +
          "  NULL AS INDEX_QUALIFIER, ci.relname AS INDEX_NAME, " +
          "  CASE i.indisclustered " +
          "    WHEN true THEN " + DatabaseMetaData.tableIndexClustered +
          "    ELSE CASE am.amname " +
          "      WHEN 'hash' THEN " + DatabaseMetaData.tableIndexHashed +
          "      ELSE " + DatabaseMetaData.tableIndexOther +
          "    END " +
          "  END AS TYPE, " +
          "  (information_schema._pg_expandarray(i.indkey)).n AS ORDINAL_POSITION, " +
          "  ci.reltuples AS CARDINALITY, " +
          "  ci.relpages AS PAGES, " +
          "  pg_catalog.pg_get_expr(i.indpred, i.indrelid) AS FILTER_CONDITION, " +
          "  ci.oid AS CI_OID, " +
          "  i.indoption AS I_INDOPTION, " +
          (if (connection.haveMinimumServerVersion(ServerVersion.v9_6)) "  am.amname AS AM_NAME, "
           else "  am.amcanorder AS AM_CANORDER, ") +
          "  d.description AS REMARKS " +
          "FROM pg_catalog.pg_class ct " +
          "  JOIN pg_catalog.pg_namespace n ON (ct.relnamespace = n.oid) " +
          "  JOIN pg_catalog.pg_index i ON (ct.oid = i.indrelid) " +
          "  JOIN pg_catalog.pg_class ci ON (ci.oid = i.indexrelid) " +
          "  JOIN pg_catalog.pg_am am ON (ci.relam = am.oid) " +
          "  LEFT JOIN pg_catalog.pg_description d ON (ci.oid = d.objoid) " +
          "WHERE true "
      )

      if (schema != null) {
        sql.append(" AND n.nspname = ?")
        args.add(schema)
      }

      sql.append(" AND ct.relname = ?")
      args.add(tableName)

      if (unique) {
        sql.append(" AND i.indisunique ")
      }

      sql.append(") AS tmp")
    } else {
      sql.append(
        // language=sql
        "SELECT current_database() AS \"TABLE_CAT\", n.nspname AS \"TABLE_SCHEM\", " +
          " ct.relname AS \"TABLE_NAME\", NOT i.indisunique AS \"NON_UNIQUE\", NULL AS \"INDEX_QUALIFIER\", ci.relname AS \"INDEX_NAME\", " +
          " CASE i.indisclustered " +
          " WHEN true THEN " + DatabaseMetaData.tableIndexClustered +
          " ELSE CASE am.amname " +
          " WHEN 'hash' THEN " + DatabaseMetaData.tableIndexHashed +
          " ELSE " + DatabaseMetaData.tableIndexOther +
          " END " +
          " END AS \"TYPE\", " +
          " a.attnum AS \"ORDINAL_POSITION\", " +
          " CASE WHEN i.indexprs IS NULL THEN a.attname " +
          " ELSE pg_catalog.pg_get_indexdef(ci.oid,a.attnum,false) END AS \"COLUMN_NAME\", " +
          " NULL AS \"ASC_OR_DESC\", " +
          " ci.reltuples AS \"CARDINALITY\", " +
          " ci.relpages AS \"PAGES\", " +
          " pg_catalog.pg_get_expr(i.indpred, i.indrelid) AS \"FILTER_CONDITION\", " +
          " null AS \"REMARKS\" " +
          " FROM pg_catalog.pg_namespace n, pg_catalog.pg_class ct, pg_catalog.pg_class ci, " +
          " pg_catalog.pg_attribute a, pg_catalog.pg_am am " +
          ", pg_catalog.pg_index i " +
          " WHERE ct.oid=i.indrelid AND ci.oid=i.indexrelid AND a.attrelid=ci.oid AND ci.relam=am.oid " +
          " AND n.oid = ct.relnamespace "
      )

      if (schema != null) {
        sql.append(" AND n.nspname = ?")
        args.add(schema)
      }

      sql.append(" AND ct.relname = ?")
      args.add(tableName)
      if (unique) {
        sql.append(" AND i.indisunique ")
      }
    }

    sql.append(" ORDER BY \"NON_UNIQUE\", \"TYPE\", \"INDEX_NAME\", \"ORDINAL_POSITION\" ")

    executeMetadataStatement(sql.toString(), args)
      .unwrap(classOf[PgResultSet])
      .upperCaseFieldLabels()
  }

  // ** JDBC 2 Extensions **

  @throws[SQLException]
  override def supportsResultSetType(`type`: Int): Boolean = {
    // The only type we don't support
    `type` != ResultSet.TYPE_SCROLL_SENSITIVE
  }

  @throws[SQLException]
  override def supportsResultSetConcurrency(`type`: Int, concurrency: Int): Boolean = {
    // These combinations are not supported!
    if (`type` == ResultSet.TYPE_SCROLL_SENSITIVE) {
      return false
    }

    // We do support Updateable ResultSets
    if (concurrency == ResultSet.CONCUR_UPDATABLE) {
      return true
    }

    // Everything else we do
    true
  }

  /* lots of unsupported stuff... */
  @throws[SQLException]
  override def ownUpdatesAreVisible(`type`: Int): Boolean = {
    true
  }

  @throws[SQLException]
  override def ownDeletesAreVisible(`type`: Int): Boolean = {
    true
  }

  @throws[SQLException]
  override def ownInsertsAreVisible(`type`: Int): Boolean = {
    // indicates that
    true
  }

  @throws[SQLException]
  override def othersUpdatesAreVisible(`type`: Int): Boolean = {
    false
  }

  @throws[SQLException]
  override def othersDeletesAreVisible(i: Int): Boolean = {
    false
  }

  @throws[SQLException]
  override def othersInsertsAreVisible(`type`: Int): Boolean = {
    false
  }

  @throws[SQLException]
  override def updatesAreDetected(`type`: Int): Boolean = {
    false
  }

  @throws[SQLException]
  override def deletesAreDetected(i: Int): Boolean = {
    false
  }

  @throws[SQLException]
  override def insertsAreDetected(`type`: Int): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsBatchUpdates(): Boolean = {
    true
  }

  @throws[SQLException]
  override def getUDTs(
      catalog: String | Null,
      schemaPattern: String | Null,
      typeNamePattern: String | Null,
      types: Array[Int] | Null
  ): ResultSet = {
    var schemaPatternVar: String | Null = schemaPattern
    var typeNamePatternVar: String | Null = typeNamePattern

    val currentCatalog: String = connection.getCatalog()
    val f = new Array[Field](7)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("TYPE_CAT", Oid.VARCHAR)
    f(1) = new Field("TYPE_SCHEM", Oid.VARCHAR)
    f(2) = new Field("TYPE_NAME", Oid.VARCHAR)
    f(3) = new Field("CLASS_NAME", Oid.VARCHAR)
    f(4) = new Field("DATA_TYPE", Oid.INT4)
    f(5) = new Field("REMARKS", Oid.VARCHAR)
    f(6) = new Field("BASE_TYPE", Oid.INT2)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }

    var sql: String = "select " +
      "current_database() as \"TYPE_CAT\", n.nspname as \"TYPE_SCHEM\", t.typname as \"TYPE_NAME\", null as \"CLASS_NAME\", " +
      "CASE WHEN t.typtype='c' then " + Types.STRUCT + " else " +
      Types.DISTINCT +
      " end as \"DATA_TYPE\", pg_catalog.obj_description(t.oid, 'pg_type')  " +
      "as \"REMARKS\", CASE WHEN t.typtype = 'd' then  (select CASE"
    val typeInfo: TypeInfo = connection.getTypeInfo()

    val sqlwhen = new StringBuilder()
    val i: Iterator[Integer] = typeInfo.getPGTypeOidsWithSQLTypes()
    while (i.hasNext()) {
      val typOid: Integer = i.next()
      // NB: Java Integers are signed 32-bit integers, but oids are unsigned 32-bit integers.
      // We must therefore map it to a positive long value before writing it into the query,
      // or we'll be unable to correctly handle ~ half of the oid space.
      val longTypOid: Long = typeInfo.intOidToLong(typOid.intValue())
      val sqlType: Int = typeInfo.getSQLType(typOid.intValue())

      sqlwhen.append(" when base_type.oid = ").append(longTypOid).append(" then ").append(sqlType)
    }
    sql += sqlwhen.toString()

    sql += " else " + Types.OTHER + " end from pg_type base_type where base_type.oid=t.typbasetype) " +
      "else null end as \"BASE_TYPE\" " +
      "from pg_catalog.pg_type t, pg_catalog.pg_namespace n where t.typnamespace = n.oid and n.nspname != 'pg_catalog' and n.nspname != 'pg_toast'"

    val toAdd = new StringBuilder()
    if (types != null) {
      toAdd.append(" and (false ")
      for (`type` <- types) {
        if (`type` == Types.STRUCT) {
          toAdd.append(" or t.typtype = 'c'")
        } else if (`type` == Types.DISTINCT) {
          toAdd.append(" or t.typtype = 'd'")
        }
      }
      toAdd.append(" ) ")
    } else {
      toAdd.append(" and t.typtype IN ('c','d') ")
    }
    // spec says that if typeNamePattern is a fully qualified name
    // then the schema and catalog are ignored

    if (typeNamePatternVar != null) {
      // search for qualifier
      val firstQualifier: Int = typeNamePatternVar.indexOf('.')
      val secondQualifier: Int = typeNamePatternVar.lastIndexOf('.')

      if (firstQualifier != -1) {
        // if one of them is -1 they both will be
        if (firstQualifier != secondQualifier) {
          // we have a catalog.schema.typename, ignore catalog
          schemaPatternVar = typeNamePatternVar.substring(firstQualifier + 1, secondQualifier)
        } else {
          // we just have a schema.typename
          schemaPatternVar = typeNamePatternVar.substring(0, firstQualifier)
        }
        // strip out just the typeName
        typeNamePatternVar = typeNamePatternVar.substring(secondQualifier + 1)
      }
      toAdd.append(" and t.typname like ").append(escapeQuotes(typeNamePatternVar))
    }

    // schemaPattern may have been modified above
    if (schemaPatternVar != null) {
      toAdd.append(" and n.nspname like ").append(escapeQuotes(schemaPatternVar))
    }
    sql += toAdd.toString()

    if (connection.getHideUnprivilegedObjects() &&
      connection.haveMinimumServerVersion(ServerVersion.v9_2)) {
      sql += " AND has_type_privilege(t.oid, 'USAGE')"
    }

    sql += " order by \"DATA_TYPE\", \"TYPE_SCHEM\", \"TYPE_NAME\" "
    createMetaDataStatement().executeQuery(sql)
  }

  @throws[SQLException]
  override def getConnection(): Connection = {
    connection
  }

  @throws[SQLException]
  protected[jdbc] def createMetaDataStatement(): Statement = {
    val statement: Statement = connection.createStatement(
      ResultSet.TYPE_SCROLL_INSENSITIVE,
      ResultSet.CONCUR_READ_ONLY
    )
    statement.closeOnCompletion()
    statement
  }

  @throws[SQLException]
  private def executeMetadataStatement(sql: String, args: List[String]): ResultSet = {
    prepareMetaDataStatement(sql, args).executeQuery()
  }

  @throws[SQLException]
  private def prepareMetaDataStatement(sql: String, args: List[String]): PreparedStatement = {
    val ps: PreparedStatement = connection.prepareStatement(
      sql,
      ResultSet.TYPE_SCROLL_INSENSITIVE,
      ResultSet.CONCUR_READ_ONLY
    )
    var i: Int = 0
    while (i < args.size()) {
      val arg: String = args.get(i)
      ps.setString(i + 1, arg)
      i += 1
    }
    // We know the statements won't be reused after processing the ResultSet, so we configure
    // the statement to close on ResultSet.close. It enables the query to release to the pool,
    // so the query gets server-prepared
    ps.closeOnCompletion()
    ps
  }

  @throws[SQLException]
  override def getMaxLogicalLobSize(): Long = {
    0
  }

  @throws[SQLException]
  override def supportsRefCursors(): Boolean = {
    true
  }

  @throws[SQLException]
  override def getRowIdLifetime(): RowIdLifetime = {
    throw Driver.notImplemented(this.getClass(), "getRowIdLifetime()")
  }

  @throws[SQLException]
  override def supportsStoredFunctionsUsingCallSyntax(): Boolean = {
    true
  }

  @throws[SQLException]
  override def autoCommitFailureClosesAllResultSets(): Boolean = {
    false
  }

  @throws[SQLException]
  override def getClientInfoProperties(): ResultSet = {
    val f = new Array[Field](4)
    f(0) = new Field("NAME", Oid.VARCHAR)
    f(1) = new Field("MAX_LEN", Oid.INT4)
    f(2) = new Field("DEFAULT_VALUE", Oid.VARCHAR)
    f(3) = new Field("DESCRIPTION", Oid.VARCHAR)

    val v: List[Tuple] = new ArrayList[Tuple]()

    if (connection.haveMinimumServerVersion(ServerVersion.v9_0)) {
      val tuple = new Array[Array[Byte] | Null](4)
      tuple(0) = connection.encodeString("ApplicationName")
      tuple(1) = connection.encodeString(Integer.toString(getMaxNameLength()))
      tuple(2) = connection.encodeString("")
      tuple(3) = connection
        .encodeString("The name of the application currently utilizing the connection.")
      v.add(new Tuple(tuple))
    }

    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def isWrapperFor(iface: Class[?]): Boolean = {
    iface.isAssignableFrom(getClass())
  }

  @throws[SQLException]
  override def unwrap[T](iface: Class[T]): T = {
    if (iface.isAssignableFrom(getClass())) {
      return iface.cast(this)
    }
    throw new SQLException("Cannot unwrap to " + iface.getName())
  }

  @throws[SQLException]
  override def getFunctions(
      catalog: String | Null,
      schemaPattern: String | Null,
      functionNamePattern: String | Null
  ): ResultSet = {

    val currentCatalog: String = connection.getCatalog()
    val f = new Array[Field](7)
    val v: List[Tuple] = new ArrayList[Tuple]() // The new ResultSet tuple stuff

    f(0) = new Field("FUNCTION_CAT", Oid.VARCHAR)
    f(1) = new Field("FUNCTION_SCHEM", Oid.VARCHAR)
    f(2) = new Field("FUNCTION_NAME", Oid.VARCHAR)
    f(5) = new Field("REMARKS", Oid.VARCHAR)
    f(4) = new Field("FUNCTION_TYPE", Oid.INT2)
    f(6) = new Field("SPECIFIC_NAME", Oid.VARCHAR)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }

    // The pg_get_function_result only exists 8.4 or later
    val pgFuncResultExists: Boolean = connection.haveMinimumServerVersion(ServerVersion.v8_4)

    // Use query that support pg_get_function_result to get function result, else unknown is defaulted
    var funcTypeSql: String = "" + DatabaseMetaData.functionResultUnknown + " "
    if (pgFuncResultExists) {
      funcTypeSql = " CASE " +
        "   WHEN (format_type(p.prorettype, null) = 'unknown') THEN " + DatabaseMetaData.functionResultUnknown +
        "   WHEN " +
        "     (substring(pg_get_function_result(p.oid) from 0 for 6) = 'TABLE') OR " +
        "     (substring(pg_get_function_result(p.oid) from 0 for 6) = 'SETOF') THEN " + DatabaseMetaData.functionReturnsTable +
        "   ELSE " + DatabaseMetaData.functionNoTable +
        " END "
    }

    // Build query and result
    val sql = new StringBuilder(
      // language=sql
      "SELECT current_database() AS \"FUNCTION_CAT\", " +
        " n.nspname AS \"FUNCTION_SCHEM\", p.proname AS \"FUNCTION_NAME\", " +
        " d.description AS \"REMARKS\", " +
        funcTypeSql + " AS \"FUNCTION_TYPE\", " +
        " p.proname || '_' || p.oid AS \"SPECIFIC_NAME\" " +
        "FROM pg_catalog.pg_proc p " +
        "INNER JOIN pg_catalog.pg_namespace n ON p.pronamespace=n.oid " +
        "LEFT JOIN pg_catalog.pg_description d ON p.oid=d.objoid " +
        "WHERE true  "
    )

    val args: List[String] = new ArrayList[String]()
    if (connection.haveMinimumServerVersion(ServerVersion.v11)) {
      sql.append(" AND p.prokind='f'")
    }
    /*
    if the user provides a schema then search inside the schema for it
     */
    if (schemaPattern != null) {
      sql.append(" AND n.nspname LIKE ?")
      args.add(schemaPattern)
    }
    if (functionNamePattern != null) {
      sql.append(" AND p.proname LIKE ?")
      args.add(functionNamePattern)
    }
    if (connection.getHideUnprivilegedObjects()) {
      sql.append(" AND has_function_privilege(p.oid,'EXECUTE')")
    }
    sql.append(" ORDER BY \"FUNCTION_SCHEM\", \"FUNCTION_NAME\", p.oid::text ")

    executeMetadataStatement(sql.toString(), args)
  }

  @throws[SQLException]
  override def getFunctionColumns(
      catalog: String | Null,
      schemaPattern: String | Null,
      functionNamePattern: String | Null,
      columnNamePattern: String | Null
  ): ResultSet = {
    val columns: Int = 17
    val currentCatalog: String = connection.getCatalog()

    val f = new Array[Field](columns)
    val v: List[Tuple] = new ArrayList[Tuple]()

    f(0) = new Field("FUNCTION_CAT", Oid.VARCHAR)
    f(1) = new Field("FUNCTION_SCHEM", Oid.VARCHAR)
    f(2) = new Field("FUNCTION_NAME", Oid.VARCHAR)
    f(3) = new Field("COLUMN_NAME", Oid.VARCHAR)
    f(4) = new Field("COLUMN_TYPE", Oid.INT2)
    f(5) = new Field("DATA_TYPE", Oid.INT2)
    f(6) = new Field("TYPE_NAME", Oid.VARCHAR)
    f(7) = new Field("PRECISION", Oid.INT2)
    f(8) = new Field("LENGTH", Oid.INT4)
    f(9) = new Field("SCALE", Oid.INT2)
    f(10) = new Field("RADIX", Oid.INT2)
    f(11) = new Field("NULLABLE", Oid.INT2)
    f(12) = new Field("REMARKS", Oid.VARCHAR)
    f(13) = new Field("CHAR_OCTET_LENGTH", Oid.INT4)
    f(14) = new Field("ORDINAL_POSITION", Oid.INT4)
    f(15) = new Field("IS_NULLABLE", Oid.VARCHAR)
    f(16) = new Field("SPECIFIC_NAME", Oid.VARCHAR)

    if (catalog != null && !catalog.equals(currentCatalog)) {
      return createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
    }

    val sql = new StringBuilder(
      "SELECT current_database() AS current_database, n.nspname,p.proname,p.prorettype,p.proargtypes, t.typtype,t.typrelid, " +
        " p.proargnames, p.proargmodes, p.proallargtypes, p.oid " +
        " FROM pg_catalog.pg_proc p, pg_catalog.pg_namespace n, pg_catalog.pg_type t " +
        " WHERE p.pronamespace=n.oid AND p.prorettype=t.oid "
    )
    val args: List[String] = new ArrayList[String]()
    if (schemaPattern != null) {
      sql.append(" AND n.nspname LIKE ?")
      args.add(schemaPattern)
    }
    if (functionNamePattern != null) {
      sql.append(" AND p.proname LIKE ?")
      args.add(functionNamePattern)
    }
    sql.append(" ORDER BY n.nspname, p.proname, p.oid::text ")

    val isnullableUnknown: Array[Byte] = new Array[Byte](0)

    val stmt: PreparedStatement = prepareMetaDataStatement(sql.toString(), args)
    val rs: ResultSet = stmt.executeQuery()
    val catalogName: Array[Byte] = currentCatalog.getBytes(Charset.defaultCharset())
    while (rs.next()) {
      val schema: Array[Byte] = rs.getBytes("nspname")
      val functionName: Array[Byte] = rs.getBytes("proname")
      val specificName: Array[Byte] | Null =
        connection.encodeString(rs.getString("proname") + "_" + rs.getString("oid"))
      val returnType: Int = rs.getLong("prorettype").toInt
      val returnTypeType: String | Null = rs.getString("typtype")
      val returnTypeRelid: Int = rs.getLong("typrelid").toInt

      val strArgTypes: String = castNonNull(rs.getString("proargtypes"))
      val st = new StringTokenizer(strArgTypes)
      val argTypes: List[java.lang.Long] = new ArrayList[java.lang.Long]()
      while (st.hasMoreTokens()) {
        argTypes.add(java.lang.Long.valueOf(st.nextToken()))
      }

      var argNames: Array[String] | Null = null
      val argNamesArray: SqlArray | Null = rs.getArray("proargnames")
      if (argNamesArray != null) {
        argNames = argNamesArray.getArray().asInstanceOf[Array[String]]
      }

      var argModes: Array[String] | Null = null
      val argModesArray: SqlArray | Null = rs.getArray("proargmodes")
      if (argModesArray != null) {
        argModes = argModesArray.getArray().asInstanceOf[Array[String]]
      }

      var numArgs: Int = argTypes.size()

      var allArgTypes: Array[java.lang.Long] | Null = null
      val allArgTypesArray: SqlArray | Null = rs.getArray("proallargtypes")
      if (allArgTypesArray != null) {
        allArgTypes = allArgTypesArray.getArray().asInstanceOf[Array[java.lang.Long]]
        numArgs = allArgTypes.length
      }

      // decide if we are returning a single column result.
      if ("b".equals(returnTypeType) || "d".equals(returnTypeType) || "e".equals(returnTypeType) ||
        ("p".equals(returnTypeType) && argModesArray == null)) {
        val tuple = new Array[Array[Byte] | Null](columns)
        tuple(0) = catalogName
        tuple(1) = schema
        tuple(2) = functionName
        tuple(3) = connection.encodeString("returnValue")
        tuple(4) = connection
          .encodeString(Integer.toString(DatabaseMetaData.functionReturn))
        tuple(5) = connection
          .encodeString(Integer.toString(connection.getTypeInfo().getSQLType(returnType)))
        tuple(6) = connection.encodeString(connection.getTypeInfo().getPGType(returnType))
        tuple(7) = null
        tuple(8) = null
        tuple(9) = null
        tuple(10) = null
        tuple(11) = connection
          .encodeString(Integer.toString(DatabaseMetaData.functionNullableUnknown))
        tuple(12) = null
        tuple(14) = connection.encodeString(Integer.toString(0))
        tuple(15) = isnullableUnknown
        tuple(16) = specificName

        v.add(new Tuple(tuple))
      }

      // Add a row for each argument.
      var i: Int = 0
      while (i < numArgs) {
        val tuple = new Array[Array[Byte] | Null](columns)
        tuple(0) = catalogName
        tuple(1) = schema
        tuple(2) = functionName

        if (argNames != null) {
          tuple(3) = connection.encodeString(argNames(i))
        } else {
          tuple(3) = connection.encodeString("$" + (i + 1))
        }

        var columnMode: Int = DatabaseMetaData.functionColumnIn
        if (argModes != null && argModes(i) != null) {
          if ("o".equals(argModes(i))) {
            columnMode = DatabaseMetaData.functionColumnOut
          } else if ("b".equals(argModes(i))) {
            columnMode = DatabaseMetaData.functionColumnInOut
          } else if ("t".equals(argModes(i))) {
            columnMode = DatabaseMetaData.functionReturn
          }
        }

        tuple(4) = connection.encodeString(Integer.toString(columnMode))

        var argOid: Int = 0
        if (allArgTypes != null) {
          argOid = allArgTypes(i).intValue()
        } else {
          argOid = argTypes.get(i).intValue()
        }

        tuple(5) =
          connection.encodeString(Integer.toString(connection.getTypeInfo().getSQLType(argOid)))
        tuple(6) = connection.encodeString(connection.getTypeInfo().getPGType(argOid))
        tuple(7) = null
        tuple(8) = null
        tuple(9) = null
        tuple(10) = null
        tuple(11) =
          connection.encodeString(Integer.toString(DatabaseMetaData.functionNullableUnknown))
        tuple(12) = null
        tuple(14) = connection.encodeString(Integer.toString(i + 1))
        tuple(15) = isnullableUnknown
        tuple(16) = specificName

        v.add(new Tuple(tuple))
        i += 1
      }

      // if we are returning a multi-column result.
      if ("c".equals(returnTypeType) || ("p".equals(returnTypeType) && argModesArray != null)) {
        val columnstmt: PreparedStatement = connection.prepareStatement(
          "SELECT a.attname,a.atttypid FROM pg_catalog.pg_attribute a " +
            " WHERE a.attrelid = ?" +
            " AND NOT a.attisdropped AND a.attnum > 0 ORDER BY a.attnum "
        )
        columnstmt.setInt(1, returnTypeRelid)
        val columnrs: ResultSet = columnstmt.executeQuery()
        while (columnrs.next()) {
          val columnTypeOid: Int = columnrs.getLong("atttypid").toInt
          val tuple = new Array[Array[Byte] | Null](columns)
          tuple(0) = catalogName
          tuple(1) = schema
          tuple(2) = functionName
          tuple(3) = columnrs.getBytes("attname")
          tuple(4) = connection
            .encodeString(Integer.toString(DatabaseMetaData.functionColumnResult))
          tuple(5) = connection
            .encodeString(Integer.toString(connection.getTypeInfo().getSQLType(columnTypeOid)))
          tuple(6) = connection.encodeString(connection.getTypeInfo().getPGType(columnTypeOid))
          tuple(7) = null
          tuple(8) = null
          tuple(9) = null
          tuple(10) = null
          tuple(11) = connection
            .encodeString(Integer.toString(DatabaseMetaData.functionNullableUnknown))
          tuple(12) = null
          tuple(14) = connection.encodeString(Integer.toString(0))
          tuple(15) = isnullableUnknown
          tuple(16) = specificName

          v.add(new Tuple(tuple))
        }
        columnrs.close()
        columnstmt.close()
      }
    }
    rs.close()
    stmt.close()

    createMetaDataStatement().asInstanceOf[BaseStatement].createDriverResultSet(f, v)
  }

  @throws[SQLException]
  override def getPseudoColumns(
      catalog: String | Null,
      schemaPattern: String | Null,
      tableNamePattern: String | Null,
      columnNamePattern: String | Null
  ): ResultSet = {
    throw Driver.notImplemented(this.getClass(), "getPseudoColumns(String, String, String, String)")
  }

  @throws[SQLException]
  override def generatedKeyAlwaysReturned(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsSavepoints(): Boolean = {
    true
  }

  @throws[SQLException]
  override def supportsNamedParameters(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsMultipleOpenResults(): Boolean = {
    false
  }

  @throws[SQLException]
  override def supportsGetGeneratedKeys(): Boolean = {
    // We don't support returning generated keys by column index,
    // but that should be a rarer case than the ones we do support.
    //
    true
  }

  @throws[SQLException]
  override def getSuperTypes(
      catalog: String | Null,
      schemaPattern: String | Null,
      typeNamePattern: String | Null
  ): ResultSet = {
    throw Driver.notImplemented(this.getClass(), "getSuperTypes(String,String,String)")
  }

  @throws[SQLException]
  override def getSuperTables(
      catalog: String | Null,
      schemaPattern: String | Null,
      tableNamePattern: String | Null
  ): ResultSet = {
    throw Driver.notImplemented(this.getClass(), "getSuperTables(String,String,String,String)")
  }

  @throws[SQLException]
  override def getAttributes(
      catalog: String | Null,
      schemaPattern: String | Null,
      typeNamePattern: String | Null,
      attributeNamePattern: String | Null
  ): ResultSet = {
    throw Driver.notImplemented(this.getClass(), "getAttributes(String,String,String,String)")
  }

  @throws[SQLException]
  override def supportsResultSetHoldability(holdability: Int): Boolean = {
    true
  }

  @throws[SQLException]
  override def getResultSetHoldability(): Int = {
    ResultSet.HOLD_CURSORS_OVER_COMMIT
  }

  @throws[SQLException]
  override def getDatabaseMajorVersion(): Int = {
    connection.getServerMajorVersion()
  }

  @throws[SQLException]
  override def getDatabaseMinorVersion(): Int = {
    connection.getServerMinorVersion()
  }

  override def getJDBCMajorVersion(): Int = {
    DriverInfo.JDBC_MAJOR_VERSION
  }

  override def getJDBCMinorVersion(): Int = {
    DriverInfo.JDBC_MINOR_VERSION
  }

  @throws[SQLException]
  override def getSQLStateType(): Int = {
    DatabaseMetaData.sqlStateSQL
  }

  @throws[SQLException]
  override def locatorsUpdateCopy(): Boolean = {
    /*
     * Currently LOB's aren't updateable at all, so it doesn't matter what we return. We don't throw
     * the notImplemented Exception because the 1.5 JDK's CachedRowSet calls this method regardless
     * of whether large objects are used.
     */
    true
  }

  @throws[SQLException]
  override def supportsStatementPooling(): Boolean = {
    false
  }
}

object PgDatabaseMetaData {

  private val tableTypeClauses: Map[String, Map[String, String]] = {
    val tableTypeClauses = new HashMap[String, Map[String, String]]()
    var ht: Map[String, String] = new HashMap[String, String]()
    tableTypeClauses.put("TABLE", ht)
    ht.put("SCHEMAS", "c.relkind = 'r' AND n.nspname !~ '^pg_' AND n.nspname <> 'information_schema'")
    ht.put("NOSCHEMAS", "c.relkind = 'r' AND c.relname !~ '^pg_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("PARTITIONED TABLE", ht)
    ht.put("SCHEMAS", "c.relkind = 'p' AND n.nspname !~ '^pg_' AND n.nspname <> 'information_schema'")
    ht.put("NOSCHEMAS", "c.relkind = 'p' AND c.relname !~ '^pg_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("VIEW", ht)
    ht.put(
      "SCHEMAS",
      "c.relkind = 'v' AND n.nspname <> 'pg_catalog' AND n.nspname <> 'information_schema'"
    )
    ht.put("NOSCHEMAS", "c.relkind = 'v' AND c.relname !~ '^pg_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("INDEX", ht)
    ht.put(
      "SCHEMAS",
      "c.relkind = 'i' AND n.nspname !~ '^pg_' AND n.nspname <> 'information_schema'"
    )
    ht.put("NOSCHEMAS", "c.relkind = 'i' AND c.relname !~ '^pg_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("PARTITIONED INDEX", ht)
    ht.put("SCHEMAS", "c.relkind = 'I' AND n.nspname !~ '^pg_' AND n.nspname <> 'information_schema'")
    ht.put("NOSCHEMAS", "c.relkind = 'I' AND c.relname !~ '^pg_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("SEQUENCE", ht)
    ht.put("SCHEMAS", "c.relkind = 'S'")
    ht.put("NOSCHEMAS", "c.relkind = 'S'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("TYPE", ht)
    ht.put(
      "SCHEMAS",
      "c.relkind = 'c' AND n.nspname !~ '^pg_' AND n.nspname <> 'information_schema'"
    )
    ht.put("NOSCHEMAS", "c.relkind = 'c' AND c.relname !~ '^pg_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("SYSTEM TABLE", ht)
    ht.put(
      "SCHEMAS",
      "c.relkind = 'r' AND (n.nspname = 'pg_catalog' OR n.nspname = 'information_schema')"
    )
    ht.put(
      "NOSCHEMAS",
      "c.relkind = 'r' AND c.relname ~ '^pg_' AND c.relname !~ '^pg_toast_' AND c.relname !~ '^pg_temp_'"
    )
    ht = new HashMap[String, String]()
    tableTypeClauses.put("SYSTEM TOAST TABLE", ht)
    ht.put("SCHEMAS", "c.relkind = 'r' AND n.nspname = 'pg_toast'")
    ht.put("NOSCHEMAS", "c.relkind = 'r' AND c.relname ~ '^pg_toast_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("SYSTEM TOAST INDEX", ht)
    ht.put("SCHEMAS", "c.relkind = 'i' AND n.nspname = 'pg_toast'")
    ht.put("NOSCHEMAS", "c.relkind = 'i' AND c.relname ~ '^pg_toast_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("SYSTEM VIEW", ht)
    ht.put(
      "SCHEMAS",
      "c.relkind = 'v' AND (n.nspname = 'pg_catalog' OR n.nspname = 'information_schema') "
    )
    ht.put("NOSCHEMAS", "c.relkind = 'v' AND c.relname ~ '^pg_'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("SYSTEM INDEX", ht)
    ht.put(
      "SCHEMAS",
      "c.relkind = 'i' AND (n.nspname = 'pg_catalog' OR n.nspname = 'information_schema') "
    )
    ht.put(
      "NOSCHEMAS",
      "c.relkind = 'v' AND c.relname ~ '^pg_' AND c.relname !~ '^pg_toast_' AND c.relname !~ '^pg_temp_'"
    )
    ht = new HashMap[String, String]()
    tableTypeClauses.put("TEMPORARY TABLE", ht)
    ht.put("SCHEMAS", "c.relkind IN ('r','p') AND n.nspname ~ '^pg_temp_' ")
    ht.put("NOSCHEMAS", "c.relkind IN ('r','p') AND c.relname ~ '^pg_temp_' ")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("TEMPORARY INDEX", ht)
    ht.put("SCHEMAS", "c.relkind = 'i' AND n.nspname ~ '^pg_temp_' ")
    ht.put("NOSCHEMAS", "c.relkind = 'i' AND c.relname ~ '^pg_temp_' ")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("TEMPORARY VIEW", ht)
    ht.put("SCHEMAS", "c.relkind = 'v' AND n.nspname ~ '^pg_temp_' ")
    ht.put("NOSCHEMAS", "c.relkind = 'v' AND c.relname ~ '^pg_temp_' ")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("TEMPORARY SEQUENCE", ht)
    ht.put("SCHEMAS", "c.relkind = 'S' AND n.nspname ~ '^pg_temp_' ")
    ht.put("NOSCHEMAS", "c.relkind = 'S' AND c.relname ~ '^pg_temp_' ")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("FOREIGN TABLE", ht)
    ht.put("SCHEMAS", "c.relkind = 'f'")
    ht.put("NOSCHEMAS", "c.relkind = 'f'")
    ht = new HashMap[String, String]()
    tableTypeClauses.put("MATERIALIZED VIEW", ht)
    ht.put("SCHEMAS", "c.relkind = 'm'")
    ht.put("NOSCHEMAS", "c.relkind = 'm'")
    tableTypeClauses
  }

  /** Parse an String of ACLs into a List of ACLs.
    */
  private def parseACLArray(aclString: String | Null): List[String] = {
    val acls: List[String] = new ArrayList[String]()
    if (aclString == null || aclString.isEmpty()) {
      return acls
    }
    var inQuotes: Boolean = false
    // start at 1 because of leading "{"
    var beginIndex: Int = 1
    var prevChar: Char = ' '
    var i: Int = beginIndex
    while (i < aclString.length()) {

      val c: Char = aclString.charAt(i)
      if (c == '"' && prevChar != '\\') {
        inQuotes = !inQuotes
      } else if (c == ',' && !inQuotes) {
        acls.add(aclString.substring(beginIndex, i))
        beginIndex = i + 1
      }
      prevChar = c
      i += 1
    }
    // add last element removing the trailing "}"
    acls.add(aclString.substring(beginIndex, aclString.length() - 1))

    // Strip out enclosing quotes, if any.
    var j: Int = 0
    while (j < acls.size()) {
      var acl: String = acls.get(j)
      if (acl.startsWith("\"") && acl.endsWith("\"")) {
        acl = acl.substring(1, acl.length() - 1)
        acls.set(j, acl)
      }
      j += 1
    }
    acls
  }

  /** Add the user described by the given acl to the Lists of users with the privileges described by
    * the acl.
    */
  private def addACLPrivileges(
      acl: String,
      privileges: Map[String, Map[String, List[Array[String | Null]]]]
  ): Unit = {
    val equalIndex: Int = acl.lastIndexOf("=")
    val slashIndex: Int = acl.lastIndexOf("/")
    if (equalIndex == -1) {
      return
    }

    var user: String = acl.substring(0, equalIndex)
    var grantor: String | Null = null
    if (user.isEmpty()) {
      user = "PUBLIC"
    }
    var privs: String = null
    if (slashIndex != -1) {
      privs = acl.substring(equalIndex + 1, slashIndex)
      grantor = acl.substring(slashIndex + 1, acl.length())
    } else {
      privs = acl.substring(equalIndex + 1, acl.length())
    }

    var i: Int = 0
    while (i < privs.length()) {
      val c: Char = privs.charAt(i)
      if (c != '*') {
        var sqlpriv: String = null
        var grantable: String = null
        if (i < privs.length() - 1 && privs.charAt(i + 1) == '*') {
          grantable = "YES"
        } else {
          grantable = "NO"
        }
        c match {
          case 'a' =>
            sqlpriv = "INSERT"
          case 'r' | 'p' =>
            sqlpriv = "SELECT"
          case 'w' =>
            sqlpriv = "UPDATE"
          case 'd' =>
            sqlpriv = "DELETE"
          case 'D' =>
            sqlpriv = "TRUNCATE"
          case 'R' =>
            sqlpriv = "RULE"
          case 'x' =>
            sqlpriv = "REFERENCES"
          case 't' =>
            sqlpriv = "TRIGGER"
          // the following can't be granted to a table, but
          // we'll keep them for completeness.
          case 'X' =>
            sqlpriv = "EXECUTE"
          case 'U' =>
            sqlpriv = "USAGE"
          case 'C' =>
            sqlpriv = "CREATE"
          case 'T' =>
            sqlpriv = "CREATE TEMP"
          case _ =>
            sqlpriv = "UNKNOWN"
        }

        var usersWithPermission: Map[String, List[Array[String | Null]]] | Null = privileges.get(sqlpriv)
        //noinspection Java8MapApi
        if (usersWithPermission == null) {
          usersWithPermission = new HashMap[String, List[Array[String | Null]]]()
          privileges.put(sqlpriv, usersWithPermission)
        }

        var permissionByGrantor: List[Array[String | Null]] | Null = usersWithPermission.get(user)
        //noinspection Java8MapApi
        if (permissionByGrantor == null) {
          permissionByGrantor = new ArrayList[Array[String | Null]]()
          usersWithPermission.put(user, permissionByGrantor)
        }

        val grant: Array[String | Null] = Array[String | Null](grantor, grantable)
        permissionByGrantor.add(grant)
      }
      i += 1
    }
  }
}
