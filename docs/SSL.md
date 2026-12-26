# SSL/TLS on Scala Native: findings and the design for the SSL slice

Status: **implemented** (SSL slice, 2026-11-18; research and spikes the same day, after Slice 8). Decisions in
section 8 were made by the user on 2026-11-18; section 10 records what the implementation changed or added
relative to the design.
Audience: whoever implements the SSL slice (`org.postgresql.ssl.*`, `MakeSSL`, the JDK-shaped
`javax.net.ssl` / `java.security` / `javax.crypto` shims they need, and the SSL test server). Read this
before touching those files.

Evidence lives next to this file, in `docs/ssl/`:

| File | What it is |
|---|---|
| `TlsSpike.scala` | scala-cli Scala Native program: TLS client over OpenSSL memory BIOs on a `java.net.Socket`, with Scala trust and client-certificate callbacks, SNI, ALPN, PostgreSQL `SSLRequest` and direct negotiation |
| `CertSpike.scala` | scala-cli Scala Native program: X.509 parsing (names, SAN, validity, algorithms), PEM bundles, PKCS#8 keys (plain, PBES2, legacy PBE), system trust roots, `java.net.Socket` subclass delegation |
| `spike-servers.sh` | starts the two throwaway SSL servers the spikes ran against (PostgreSQL 16 on 5433, 17 on 5435) |

---

## 1. Summary

- **pgjdbc's SSL code is pure JSSE.** `MakeSSL` asks an `SSLSocketFactory` to layer TLS over the already
  connected `java.net.Socket`, runs the handshake, then checks the host name with a `HostnameVerifier`.
  Every policy decision (which root certificates to trust, which client key to send, how to read key
  files, how to prompt for a password) lives in `org.postgresql.ssl.*` and is written against
  `javax.net.ssl`, `java.security`, `java.security.cert` and `javax.crypto`.
- **Scala Native has almost none of that.** javalib 0.5.12 lacks `SSLContext`, all key and trust managers,
  `KeyStore`, `CertificateFactory`, `KeyFactory`, `Cipher`, `X500Principal`, `LdapName`, `IDN`, `Console`
  and most JCA exceptions (section 2). The repo has only interface-level `javax.net.ssl` shims and the
  Slice 1 libcrypto bindings. The 12 ported `ssl.*` files are stubs that throw `UnsupportedOperationException`.
- **Design: keep `ssl.*` a 1:1 port and implement the JDK API underneath it on OpenSSL** (`libssl` +
  `libcrypto`, the same library the crypto shims already use). The TLS socket drives OpenSSL through two
  memory BIOs, pumped over the wrapped socket's own streams. That reproduces JSSE's layering:
  `createSocket(socket, host, port, autoClose)`, socket options and timeouts on the underlying socket, and
  `SSLException`s. Java `X509TrustManager` and `X509KeyManager` objects are called from OpenSSL
  callbacks, so pgjdbc's own managers (`LazyKeyManager`, `PKCS12KeyManager`, `PEMKeyManager`,
  `NonValidatingTM`, `SingleCertTrustManager`) and user-supplied factories work unchanged.
- **The spikes show it works** (section 4), against a server set up like pgjdbc's test server:
  - TLS 1.3 via `SSLRequest` on PostgreSQL 16 and 17, and direct negotiation with ALPN `postgresql` on 17;
  - trust decided by a Scala trust manager (accept, PKIX against `goodroot`, rejection with `badroot`);
  - client-certificate authentication with a key from `goodclient.p12`, supplied by a Scala callback
    (`certdb` authenticates with `AuthenticationOk`);
  - X.509 and key parsing that matches what the JDK returns;
  - the same code on OpenSSL 3.5 and 4.1.
- **Decisions needed from the user** (section 8): enable SSL on the main test server (pgjdbc's setup, so
  every suite then runs over TLS by default) or use a separate SSL server; whether a JKS trust store file
  must work; and the `System.console()` deviation.

---

## 2. Platform facts (verified 2026-11-18, Scala Native 0.5.12, macOS 27.2, arm64)

### 2.1 What pgjdbc's `ssl.*` imports, and what Scala Native has

From the imports of `org/postgresql/ssl/**/*.java` (13 files, 1,897 lines) plus `MakeSSL` callers.

| JDK API | Used by | javalib 0.5.12 | Repo today |
|---|---|---|---|
| `javax.net.ssl.SSLContext`, `SSLSocketFactory.getDefault`, `KeyManagerFactory`, `TrustManagerFactory` | `LibPQFactory`, `NonValidatingFactory`, `SingleCertValidatingFactory`, `DefaultJavaSSLFactory`, `DbKeyStoreSocketFactory` | missing | missing (`SSLSocketFactory` is an abstract shell with no `getDefault`) |
| `SSLSocket`, `SSLSession`, `SSLParameters` (`setApplicationProtocols`), `HostnameVerifier` | `MakeSSL`, `PGjdbcHostnameVerifier` | missing | abstract shells for `SSLSocket`, `SSLSession`, `HostnameVerifier`; no `SSLParameters` |
| `X509KeyManager`, `X509TrustManager`, `KeyManager`, `TrustManager` | all key and trust managers | missing | missing |
| `SSLException`, `SSLPeerUnverifiedException`, `SSLHandshakeException` | `MakeSSL`, tests | missing | first two shimmed; `SSLHandshakeException` missing |
| `java.security.KeyStore` (`jks` in memory, `pkcs12` from a file, `getDefaultType`, `PrivateKeyEntry`, `PasswordProtection`) | `LibPQFactory`, `PKCS12KeyManager`, `SingleCertValidatingFactory`, `DbKeyStoreSocketFactory` | missing | missing |
| `java.security.cert.CertificateFactory` (`X.509`/`X509`), `X509Certificate`, `Certificate` | everywhere | missing | `Certificate`/`X509Certificate` abstract shells only |
| `KeyFactory`, `PKCS8EncodedKeySpec`, `PrivateKey`, `Key` | `PEMKeyManager`, `LazyKeyManager` | missing | `Key` only |
| `javax.crypto.EncryptedPrivateKeyInfo`, `Cipher`, `SecretKeyFactory` (PBE), `PBEKeySpec`, `AlgorithmParameters` | `LazyKeyManager` (encrypted `.pk8`) | missing | `SecretKeyFactory` (PBKDF2 only) and `PBEKeySpec` |
| `javax.security.auth.x500.X500Principal` | `BaseX509KeyManager`, `PGjdbcHostnameVerifier`, tests | missing | missing |
| `javax.naming.ldap.LdapName`, `Rdn`, `InvalidNameException` | `PGjdbcHostnameVerifier` (CN extraction) | missing | missing |
| `java.net.IDN.toASCII` | `PGjdbcHostnameVerifier` | missing | missing |
| `javax.security.auth.callback.*` (`CallbackHandler`, `PasswordCallback`, ...) | `LibPQFactory`, key managers, tests | missing | missing |
| `java.io.Console`, `System.console()` | `LibPQFactory.ConsoleCallbackHandler` | missing (no `Console` class) | missing |
| `CertPathValidatorException` + `PKIXReason`, `CertificateParsingException`, `KeyStoreException`, `KeyManagementException`, `UnrecoverableKeyException`, `NoSuchPaddingException` | managers, `SslTest` | missing | missing |
| `NoSuchAlgorithmException`, `GeneralSecurityException`, `Principal` | many | present | n/a |
| `Base64`, `UUID`, `RandomAccessFile`, `PosixFilePermissions`, `AclFileAttributeView`, `InetAddress` | `PEMKeyManager`, `SingleCertValidatingFactory`, `BaseX509KeyManager` | present | n/a |

### 2.2 OpenSSL

- macOS (Homebrew): `openssl@3` is 3.5.9, `openssl@4` is 4.1.0; both ship `libssl` next to `libcrypto`. The
  build already finds `libcrypto` through `pkg-config` or `brew --prefix openssl@3` (`libcryptoLinkingOptions`
  in `build.sbt`); `libssl` is in the same directory, so adding `@link("ssl")` needs no new search logic.
- Linux: `libssl-dev` (or the distro's equivalent) beside the existing `libcrypto` requirement.
- **Only non-deprecated OpenSSL 3 API is used** (no `SSL_get_peer_certificate`, `ENGINE`, low-level `RSA_*`).
  The TLS spike linked against OpenSSL 4.1 unchanged and gave identical results (section 4).
- OpenSSL's default trust store is a file and a directory compiled into the library (Homebrew:
  `/opt/homebrew/etc/openssl@3/cert.pem`, 169 roots), overridable with `SSL_CERT_FILE` / `SSL_CERT_DIR`.
  The JDK's equivalent is `cacerts`.
- Legacy PKCS#5 v1.5 encryption (`PBE-MD5-DES`, which pgjdbc's documentation suggests for `.pk8` keys) needs
  OpenSSL's `legacy` provider, a separate module (`ossl-modules/legacy.dylib|so`). Without it, decryption
  fails with `unsupported`; after `OSSL_PROVIDER_load(NULL, "legacy")` and `"default"` it works.

### 2.3 Scala Native specifics

- **C callbacks cannot capture.** OpenSSL calls back into `CFuncPtr`s, which must be static functions. The
  spike stores an integer id in the `SSL` object's ex-data slot (`SSL_set_ex_data` with an index from
  `CRYPTO_get_ex_new_index`) and looks the Scala object up in a `ConcurrentHashMap[Long, Conn]`. The map
  holds the strong reference, so GC never sees a dangling pointer; a forced GC between handshakes changed
  nothing.
- **Scala 3 parsing trap**, found in the spike: `catch case t => a; 0` ends the `catch` clause at the `;`,
  so `try { ...; 1 } catch case t => x = t; 0` always evaluates to `0`. Brace the handler:
  `catch { case t => { x = t; 0 } }`.
- **`java.net.Socket` can be subclassed and fully delegated**: `getInputStream`, `getOutputStream`,
  `setSoTimeout`/`getSoTimeout`, `setTcpNoDelay`, `getKeepAlive`, buffer sizes, `isConnected`, `isClosed`,
  `getInetAddress`, `getPort` and `close` all override cleanly. A read on the underlying socket with
  `setSoTimeout(300)` throws `java.net.SocketTimeoutException` after 302 ms.
- C `long` is `Size` in Scala Native 0.5 (`CLong = Size`, `CUnsignedLong = USize`); use `.toSize`.
- As everywhere in this port, code is type-checked against the JDK but linked against javalib plus our
  shims: a missing class or member shows up only at `nativeLink` (`docs/ARRAYS.md`, `scala-native-port-hazards`).

---

## 3. How pgjdbc does SSL

### 3.1 The connection path

1. `ConnectionFactoryImpl.tryConnect` opens a plain `PGStream`. If `sslmode` is not `disable`, it sends
   `SSLRequest` (or, with `sslNegotiation=direct`, starts TLS immediately) and calls `MakeSSL.convert`. Both
   are already ported; `enableSSL` and the `sslmode` fallback logic (`prefer`, `allow`) run today and only
   fail inside `MakeSSL`.
2. `MakeSSL.convert`:
   - `SocketFactoryFactory.getSslSocketFactory(info)` picks the factory from `sslfactory`: `LibPQFactory` by
     default, or one instantiated by class name: `NonValidatingFactory`, `SingleCertValidatingFactory`,
     `DefaultJavaSSLFactory`, `DbKeyStoreSocketFactory` or a user class.
   - `factory.createSocket(stream.getSocket(), host, port, true)` layers TLS over the connected socket.
   - `setSoTimeout(connectTimeout)`, with direct negotiation `SSLParameters.setApplicationProtocols(["postgresql"])`,
     `setUseClientMode(true)`, `startHandshake()`. Any `IOException` becomes
     `PSQLException("SSL error: ...", CONNECTION_FAILURE, cause)`.
   - `LibPQFactory.throwKeyManagerException()` rethrows a key-loading error the key manager could only
     record during the handshake.
   - For `verify-full`, the `HostnameVerifier` (`PGjdbcHostnameVerifier` unless `sslhostnameverifier` names
     another class) checks the host against `getSession().getPeerCertificates()`.
   - `setSoTimeout(socketTimeout)`, `stream.changeSocket(sslSocket)`: from here `PGStream` reads and writes
     the `SSLSocket`'s streams and queries its socket options.
3. `LibPQFactory` (the default) builds an `SSLContext("TLS")` from:
   - **trust**: `NonValidatingTM` for `sslmode` below `verify-ca`; otherwise a `PKIX` `TrustManagerFactory`
     over an in-memory `jks` `KeyStore` filled with every certificate in `sslrootcert`
     (default `~/.postgresql/root.crt`; missing file gives `FileNotFoundException` in the cause chain);
   - **keys**: `PKCS12KeyManager` for `.p12`/`.pfx`, `PEMKeyManager` for PEM keys, `LazyKeyManager` for DER
     `.pk8` (default `~/.postgresql/postgresql.pk8`), all `X509KeyManager`s that load lazily, inside the
     handshake, and ask a `CallbackHandler` for the password (`sslpasswordcallback`, `sslpassword`, or the
     console).

### 3.2 What the JSSE engine does that pgjdbc relies on

- Calls `X509TrustManager.checkServerTrusted(chain, authType)` with the server's chain and fails the
  handshake if it throws, keeping the exception as the cause.
- Calls `X509KeyManager.chooseClientAlias(keyTypes, issuers, socket)` when the server requests a client
  certificate, passing the **server's list of acceptable CAs** and acceptable key types.
  `BaseX509KeyManager` only offers its certificate if its issuer is in that list and its key type is
  acceptable, so these arguments must be real. Then `getCertificateChain(alias)` and `getPrivateKey(alias)`.
- Turns TLS alerts into `SSLHandshakeException("Received fatal alert: <name>")` with JSSE's alert names
  (`unknown_ca`, `bad_certificate`, `certificate_required`, ...).
- Exposes the session: peer certificates, protocol, cipher suite (IANA names).
- Sends SNI for host names (not IP literals) by default.
- Enables TLSv1.3 and TLSv1.2 by default.

### 3.3 State of the port

All 12 ported `ssl.*` classes except `WrappedFactory` are stubs whose methods throw
`UnsupportedOperationException`; re-scale lists them as `in_progress` with 39 open issues (ISS-139..ISS-177).
`ConnectionFactoryImpl`, `SslMode`, `SslNegotiation`, `PGProperty`'s SSL properties and
`SocketFactoryFactory` are ported. The seven SSL test suites are ported but every test is `.ignore`d
(`SslTests` 1 parameterised test, `SingleCertValidatingFactoryTests` 10, `PEMKeyManagerTests` 2,
`PKCS12KeyTests` 2, `PKCS12KeyManagerTests` 1, `LibPQFactoryHostNameTests` 1, `CommonNameVerifierTests` 1).

---

## 4. Spike results

Server: `docs/ssl/spike-servers.sh` (pgjdbc's `certdir/server` certificates, pgjdbc's `pg_hba.conf`, the five
SSL test databases with `sslinfo`). Client: `docs/ssl/TlsSpike.scala` on Scala Native 0.5.12, OpenSSL 3.5.9.
Every row behaves as pgjdbc on the JVM would.

| Case | Result |
|---|---|
| `hostssldb`, trust manager accepts everything | TLSv1.3, `TLS_AES_256_GCM_SHA384`, peer `C=US,ST=CA,O=PgJdbc tests,CN=localhost`; server answers the startup message with SASL auth (`R` 10) |
| `hostssldb`, PKIX trust manager over `goodroot.crt` (`X509_verify_cert` in the callback) | handshake succeeds |
| `hostssldb`, PKIX trust manager over `badroot.crt` | handshake fails; the trust manager's exception (`self-signed certificate in certificate chain`) is kept for the cause chain |
| `certdb`, no client key | handshake succeeds; server rejects the startup (`E`) |
| `certdb`, `goodclient.p12` via the Scala client-certificate callback (`PKCS12_parse`, key re-encoded as PKCS#8 and decoded again, as a `PrivateKey.getEncoded()` round trip would) | `AuthenticationOk` (`R` 0): certificate authentication works |
| `certdb`, `badclient.p12` | server sends alert `unknown_ca`, handshake fails |
| repeated after `System.gc()` with garbage | unchanged (callback registry is GC-safe) |
| PostgreSQL 17, direct negotiation, ALPN `postgresql` | TLSv1.3, `AuthenticationOk` with the client certificate |
| PostgreSQL 17, direct negotiation, no ALPN | server closes the connection (`SSL_ERROR_ZERO_RETURN`), as libpq/pgjdbc expect |
| PostgreSQL 17, `SSLRequest` | as on 16 |
| all of the above linked against OpenSSL **4.1.0** | identical |

`docs/ssl/CertSpike.scala`, against pgjdbc's certificates and generated ones:

| Item | Result | JDK equivalent |
|---|---|---|
| Subject/issuer as RFC 2253 (`X509_NAME_print_ex`, `XN_FLAG_RFC2253`) | `CN=db.example.com,O=Spike\, Inc.,C=PL` | `X500Principal.getName()` gives the same string |
| SAN | `(2,db.example.com) (2,*.example.org) (7,127.0.0.1) (7,0:0:0:0:0:0:0:1) (1,x@example.com)` | `getSubjectAlternativeNames()`: same type ids; IPv6 in the same uncompressed form |
| PEM bundle (`PEM_read_bio_X509` loop) | 2 certificates | `CertificateFactory.generateCertificates` |
| validity, signature algorithm, public key type | `2034-05-20 13:22:23`, `sha256WithRSAEncryption`, `RSA` | `getNotAfter`, `getSigAlgName` (JDK spells it `SHA256withRSA`; map names), `getPublicKey().getAlgorithm()` |
| PEM PKCS#8 RSA and EC keys, DER `.pk8` (`d2i_AutoPrivateKey`) | RSA 2048, EC 256 | `KeyFactory.generatePrivate(PKCS8EncodedKeySpec)` |
| Encrypted `.pk8`, PBES2 AES-256-CBC (`PKCS8_decrypt`) | decrypts; wrong password gives `bad decrypt` | `EncryptedPrivateKeyInfo` + `Cipher` |
| Encrypted `.pk8`, `PBE-MD5-DES` | `unsupported` until the `legacy` provider is loaded, then decrypts | JDK decrypts it out of the box |
| System roots (`X509_STORE_set_default_paths`) | 169 roots from Homebrew `cert.pem` | `cacerts` |
| `Socket` subclass delegating to the wrapped socket | all options and timeouts pass through | JSSE's layered `SSLSocketImpl` |

---

## 5. Design (normative)

### 5.1 Principles

1. **`org.postgresql.ssl.*` and `MakeSSL` stay 1:1 ports.** All platform work is in JDK-shaped shims in the
   driver module (`scala-native-jdbc-postgres/src/main/scala/java*/`), next to the existing
   `MessageDigest`/`Mac` shims, written from the Java SE API specification. User code that implements
   `SSLSocketFactory`, `X509TrustManager`, `HostnameVerifier` or `CallbackHandler` against the JDK API keeps
   working, as it must for a drop-in replacement.
2. **One backend, OpenSSL**, through `org.postgresql.internal.openssl` bindings (a `LibSsl` object beside
   `LibCrypto`), non-deprecated 3.x API only, so 3.x and 4.x both work.
3. **Behaviour is JSSE's where pgjdbc or its tests can see it**: exception types and cause chains, alert
   names, default protocols, cipher-suite names, SNI, when callbacks run and with which arguments. Where a
   JSSE detail cannot be reproduced, the shim says so in a `// Scala Native:` comment and this document
   lists it (5.9).
4. **Shims implement what pgjdbc and the obvious user extensions need, not all of JCA.** No `Provider`
   framework, no `SSLEngine`, no server mode. `getInstance(alg, provider)` throws
   `NoSuchProviderException`.

### 5.2 The TLS socket

`internal/openssl/OpenSslSocket extends javax.net.ssl.SSLSocket`, created by the factory that
`SSLContext.getSocketFactory()` returns, for `createSocket(socket, host, port, autoClose)` (the only
`createSocket` pgjdbc calls; the connect-yourself overloads create a `Socket` and delegate to it).

- **I/O through memory BIOs** (`SSL_set_bio(ssl, rbio, wbio)` with two `BIO_s_mem`), the spike's `drive`
  loop:
  - after every `SSL_do_handshake` / `SSL_read` / `SSL_write`, drain `wbio` to the wrapped socket's
    `OutputStream` and flush;
  - on `SSL_ERROR_WANT_READ`, read once from the wrapped socket's `InputStream` into `rbio` (EOF ends with
    `EOFException`, or `SSLHandshakeException("Remote host terminated the handshake", EOFException)`
    during the handshake, as JSSE does);
  - why memory BIOs rather than `SSL_set_fd`: the wrapped socket may be any `java.net.Socket` (a user
    `socketFactory`, a proxy socket), its file descriptor is not reachable through the public API, and
    reads go through its `InputStream`, so `setSoTimeout` keeps working. A `SocketTimeoutException` leaves
    OpenSSL in `WANT_READ` with no partial record lost (the bytes not yet read are still in the kernel),
    so a later read resumes cleanly. pgjdbc relies on this (`socketTimeout`, cancel and timeout tests).
- **Streams**: `getInputStream` returns a stream whose `read` calls `SSL_read` (one record's worth at a
  time, `SSL_pending` for `available()`); `getOutputStream` writes with `SSL_write` and flushes the BIO on
  `flush()`. `PGStream` wraps these in its own buffers, so no extra buffering is needed.
- **Socket options and identity** delegate to the wrapped socket: timeouts, `TCP_NODELAY`, keep-alive,
  buffer sizes, addresses, ports, `isConnected`, `isClosed` (`PGStream` copies these when it changes
  sockets).
- **Handshake**: `startHandshake()` (and lazily the first read or write, as JSSE does) runs the handshake.
  Before it: `SSL_set_tlsext_host_name` when `host` is not an IP literal (JSSE's SNI rule), ALPN from
  `SSLParameters.getApplicationProtocols()`, protocol range from the enabled protocols.
- **close()**: send `close_notify` (`SSL_shutdown`, ignoring failure), free the `SSL` and its BIOs, then
  close the wrapped socket if `autoClose`. All native state is guarded by one lock, so a concurrent `close`
  from another thread (`Connection.abort`) cannot free the `SSL` under a reader; the reader then fails on
  the closed wrapped socket with `SocketException`, as on the JVM.
- **Defaults**: `SSL_CTX_set_min_proto_version(TLS1_2_VERSION)`; enabled protocols `TLSv1.3`, `TLSv1.2`
  (JDK default); `getEnabledCipherSuites` / `SSLSession.getCipherSuite` report IANA names
  (`SSL_CIPHER_standard_name`, which equals JSSE's naming, e.g. `TLS_AES_256_GCM_SHA384`,
  `TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384`).
- **SSLSession** (after the handshake): `getPeerCertificates()` (the full chain as `X509Certificate[]`,
  `SSLPeerUnverifiedException` if none), `getProtocol` (`SSL_get_version`: `TLSv1.3`, same names as JSSE),
  `getCipherSuite`, `getPeerHost`, `getPeerPort`, `getApplicationProtocol` (`SSL_get0_alpn_selected`).

### 5.3 Callbacks into Java managers

The `SSL_CTX` is created per `SSLContext.init` and configured with:

- `SSL_CTX_set_verify(ctx, SSL_VERIFY_PEER, NULL)` and **`SSL_CTX_set_cert_verify_callback`**: OpenSSL's own
  chain building is replaced completely by the callback, which converts the peer chain
  (`X509_STORE_CTX_get0_untrusted`, leaf first, as JSSE orders it) to `X509Certificate[]` and calls
  `trustManager.checkServerTrusted(chain, authType)`. Return 1 to accept; on any exception store it on the
  socket and return 0. `authType` is JSSE's: the key-exchange name for TLS 1.2 (`ECDHE_RSA`, `RSA`, ...)
  and `UNKNOWN` for TLS 1.3. No trust manager given to `init` means the default one (5.5).
- **`SSL_CTX_set_cert_cb`** (or `SSL_CTX_set_client_cert_cb`, which the spike used; `set_cert_cb` also
  covers TLS 1.3 post-handshake requests): when the server asks for a certificate, call
  `keyManager.chooseClientAlias(keyTypes, issuers, socket)` with:
  - `issuers`: `SSL_get_client_CA_list` converted to `X500Principal[]` (DER via `i2d_X509_NAME`);
  - `keyTypes`: JSSE's key-type names for what the server accepts (`RSA`, `EC`, `RSASSA-PSS`, `EdDSA`...),
    derived from the server's `signature_algorithms` (`SSL_get_sigalgs`) for TLS 1.3 and the certificate
    types for TLS 1.2.

  Then `getCertificateChain(alias)` and `getPrivateKey(alias)`; the chain goes in with `SSL_use_certificate`
  plus `SSL_add1_chain_cert`, the key with `SSL_use_PrivateKey`. Keys and certificates that are our own
  shim objects carry their native handles; foreign `PrivateKey`/`X509Certificate` implementations are
  converted through `getEncoded()` (PKCS#8 / DER), as the spike did. A `null` alias sends no certificate.
- **Per-connection lookup**: ex-data holds an id; a `ConcurrentHashMap[Long, OpenSslSocket]` maps it back
  (2.3). The entry is removed in `close()` and when the handshake fails.
- **Info callback** (`SSL_set_info_callback`): records the last alert sent or received, for error messages
  (5.4).

### 5.4 Errors

| Situation | JSSE behaviour to reproduce |
|---|---|
| trust manager throws `CertificateException` | `SSLHandshakeException` whose cause is that exception (pgjdbc's `SslTest` searches the cause chain) |
| PKIX validation fails in the default trust manager | `CertificateException` caused by `CertPathValidatorException` with the matching reason; `SslTest` requires `getReason().toString() == "NO_TRUST_ANCHOR"` for an unknown root. Map `X509_V_ERR_*`: `UNABLE_TO_GET_ISSUER_CERT_LOCALLY`, `SELF_SIGNED_CERT_IN_CHAIN`, `DEPTH_ZERO_SELF_SIGNED_CERT`, `UNABLE_TO_GET_ISSUER_CERT` → `PKIXReason.NO_TRUST_ANCHOR`; `CERT_HAS_EXPIRED` → `BasicReason.EXPIRED`; `CERT_NOT_YET_VALID` → `NOT_YET_VALID`; `CERT_SIGNATURE_FAILURE` → `INVALID_SIGNATURE`; `CERT_REVOKED` → `REVOKED`; others `UNSPECIFIED` |
| fatal alert received | `SSLHandshakeException("Received fatal alert: <jsse name>")` (or `SSLException` after the handshake), names from the alert number: 40 `handshake_failure`, 42 `bad_certificate`, 43 `unsupported_certificate`, 44 `certificate_revoked`, 45 `certificate_expired`, 46 `certificate_unknown`, 47 `illegal_parameter`, 48 `unknown_ca`, 51 `decrypt_error`, 70 `protocol_version`, 80 `internal_error`, 112 `unrecognized_name`, 116 `certificate_required`, 120 `no_application_protocol`. `SslTest` checks for `unknown_ca` / `decrypt_error` |
| peer closes during the handshake | `SSLHandshakeException("Remote host terminated the handshake")` caused by `EOFException` |
| socket errors (`Broken pipe`, timeouts) | propagate unchanged (`SslTest` accepts `SocketException: Broken pipe`) |
| other OpenSSL errors | `SSLException` with the `ERR_error_string_n` text; the error queue is cleared after every call |

### 5.5 JCA shims

All in the driver module, from the Java SE specification, backed by `libcrypto` where parsing or crypto is
involved. The table is the complete list the 13 `ssl` files, `MakeSSL` and the 7 test suites need.

| Shim | Behaviour |
|---|---|
| `SSLContext` (`getInstance("TLS"/"TLSv1.2"/"TLSv1.3"/"Default")`, `init(KeyManager[], TrustManager[], SecureRandom)`, `getSocketFactory`, `getDefault`, `getDefaultSSLParameters`, `getSupportedSSLParameters`) | first `X509KeyManager` and first `X509TrustManager` win, as in JSSE; `null` trust managers mean the default `TrustManagerFactory` |
| `SSLSocketFactory.getDefault()` | `SSLContext.getDefault().getSocketFactory()` (`DefaultJavaSSLFactory`) |
| `SSLParameters` | protocols, cipher suites, application protocols, SNI names, endpoint identification algorithm (stored; no JSSE endpoint identification is done, pgjdbc does its own) |
| `KeyManager`, `X509KeyManager`, `X509ExtendedKeyManager`, `TrustManager`, `X509TrustManager`, `X509ExtendedTrustManager` | interfaces as in the JDK |
| `TrustManagerFactory` (`PKIX`, `SunX509`, `getDefaultAlgorithm` = `PKIX`; `init(KeyStore)`) | an `X509TrustManager` that builds an `X509_STORE` from the key store's trusted certificates (system roots when the key store is `null`, see 5.6) and runs `X509_verify_cert` with the peer chain as untrusted certificates; errors as in 5.4. `getAcceptedIssuers` returns the anchors |
| `KeyManagerFactory` (`PKIX`, `SunX509`, `init(KeyStore, char[])`) | an `X509KeyManager` over the key store's private-key entries (`DbKeyStoreSocketFactory`) |
| `KeyStore` (`jks`, `pkcs12`, `getDefaultType` = `pkcs12`; `load(null, ...)`, `load(InputStream, char[])` for PKCS#12, `setCertificateEntry`, `getCertificate`, `getCertificateChain`, `getKey`, `getEntry` with `PasswordProtection`, `aliases`, `isKeyEntry`, `isCertificateEntry`) | in-memory entries; PKCS#12 files parsed with `PKCS12_parse`; aliases from the bag's friendly name (`X509_alias_get0`; pgjdbc's `.p12` files use `user`). A `jks` file stream throws `IOException("Invalid keystore format")`: see 8.2 |
| `CertificateFactory("X.509")` (`generateCertificate`, `generateCertificates`; PEM or DER input) | `PEM_read_bio_X509` loop / `d2i_X509` |
| `X509Certificate` implementation | holds the DER and an `X509*`: `getEncoded`, `getSubjectX500Principal`, `getIssuerX500Principal`, `getSubjectAlternativeNames` (`List(Integer, String)` per entry, JDK formatting), `getNotBefore`, `getNotAfter`, `checkValidity`, `getPublicKey`, `getSigAlgName` (JDK names, e.g. `SHA256withRSA`), `getSigAlgOID`, `getSerialNumber`, `getBasicConstraints`, `getKeyUsage`, `getVersion`, `verify(PublicKey)`; `equals`/`hashCode` on the DER |
| `X500Principal` | stores the DER; `getName()` / `getName(RFC2253)` via `XN_FLAG_RFC2253`, `RFC1779`, `CANONICAL`; `equals` on the canonical form (`X509_NAME_cmp`), as the JDK compares canonical names |
| `PrivateKey`, `PublicKey` implementations | own an `EVP_PKEY*`; `getAlgorithm` (`RSA`, `EC`, `EdDSA`, `DSA`, `RSASSA-PSS`), `getFormat` (`PKCS#8` / `X.509`), `getEncoded` |
| `KeyFactory` (`RSA`, `EC`, `DSA`, `EdDSA`), `PKCS8EncodedKeySpec`, `X509EncodedKeySpec` | `generatePrivate` with `d2i_AutoPrivateKey`; a key whose type does not match the factory algorithm throws `InvalidKeySpecException`, as the JDK's `KeyFactory("RSA")` does for an EC key (`PEMKeyManager` passes its algorithm) |
| `EncryptedPrivateKeyInfo`, `Cipher` (PBE names only), `AlgorithmParameters`, `SecretKeyFactory` PBE names | `LazyKeyManager`'s JCA sequence works unchanged: `getAlgName` gives the JDK name for the OID (`PBEWithMD5AndDES`, `PBES2`, ...); `SecretKeyFactory(PBE...)` keeps the password; `Cipher.init(DECRYPT_MODE, key, params)` keeps key and parameters; `getKeySpec(cipher)` runs `PKCS8_decrypt` with the password and returns the `PKCS8EncodedKeySpec`. A wrong password throws `InvalidKeySpecException`, as the JDK does; `LazyKeyManager` reports any `GeneralSecurityException` here as "Could not decrypt SSL key file". The OpenSSL `legacy` provider is loaded on first use of a PKCS#5 v1.5 algorithm. `// Scala Native:` this `Cipher` is a carrier, not a general cipher |
| `CertPathValidatorException` (+ `Reason`, `BasicReason`, `PKIXReason`), `CertificateParsingException`, `CertificateExpiredException`, `CertificateNotYetValidException`, `KeyStoreException`, `KeyManagementException`, `UnrecoverableKeyException`, `UnrecoverableEntryException`, `NoSuchPaddingException`, `InvalidAlgorithmParameterException`, `SSLHandshakeException`, `SSLProtocolException`, `SSLKeyException` | plain exception classes |
| `javax.security.auth.callback.{Callback, CallbackHandler, PasswordCallback, UnsupportedCallbackException}` | plain classes, as in the JDK |
| `javax.naming.ldap.{LdapName, Rdn}`, `javax.naming.InvalidNameException` | RFC 2253 parser (escapes, `#hex` values, multi-valued RDNs), enough for `PGjdbcHostnameVerifier`'s CN lookup; `Rdn.getType`/`getValue`, `LdapName.getRdns` |
| `java.net.IDN` (`toASCII` with flags, `toUnicode`) | RFC 3490: nameprep from the vendored `com.ongres.stringprep` tables (RFC 3454 B.1, B.2, C.*; already ported for SASLprep) plus `java.text.Normalizer` (ported) for NFKC, then RFC 3492 punycode. Pure Scala |

### 5.6 Default trust store

JSSE's default trust managers read `javax.net.ssl.trustStore` (+ `trustStoreType`, `trustStorePassword`) and
otherwise `cacerts`. The shim:

- `javax.net.ssl.trustStore` set: load it as a `KeyStore` of `trustStoreType` (default `pkcs12`);
- otherwise: OpenSSL's default verify paths (`X509_STORE_set_default_paths`, which honours `SSL_CERT_FILE`
  and `SSL_CERT_DIR`), i.e. the system or Homebrew CA bundle.

This only matters for `DefaultJavaSSLFactory` and `TrustManagerFactory.init(null)`; `LibPQFactory` always
trusts exactly `sslrootcert`.

### 5.7 Host name verification and console

- `PGjdbcHostnameVerifier` runs unchanged on top of `X509Certificate.getSubjectAlternativeNames`,
  `getSubjectX500Principal().getName(RFC2253)`, `LdapName` and `IDN.toASCII`. No OpenSSL host checking
  (`X509_VERIFY_PARAM_set1_host`) is enabled, because pgjdbc verifies separately, after the handshake.
- `LibPQFactory.ConsoleCallbackHandler` prompts on `System.console()`, as pgjdbc does. (Until Scala Native 0.5.14
  javalib had no console, and the handler always reported "Console is not available".) Without a console it throws
  `UnsupportedCallbackException(callback, "Console is not available")`: `PKCS12KeyManager` and `LazyKeyManager`
  check for exactly that message and report "console is not available".

### 5.8 Build

- `LibSsl` with `@link("ssl")` beside `LibCrypto`; the existing `libcryptoLinkingOptions` directory also
  serves `libssl` (rename it `opensslLinkingOptions`).
- CI: install `libssl-dev` (Linux) / `openssl@3` (macOS); the OpenSSL `legacy` module only for legacy
  `.pk8` keys.

### 5.9 Differences from JSSE that remain

| Difference | Why | Effect |
|---|---|---|
| no JKS file format | proprietary format; only PKCS#12 is parsed (JDK 9+ defaults to PKCS#12 too) | a `javax.net.ssl.trustStore` / `DbKeyStoreSocketFactory` key store must be PKCS#12; in-memory `KeyStore.getInstance("jks")` (what `LibPQFactory` uses) works |
| no `Provider` / `Security` framework | out of scope | `getInstance(alg, provider)` throws `NoSuchProviderException` |
| no `SSLEngine`, no server mode, no session resumption | pgjdbc does not use them | none for the driver |
| signature algorithm and key-type names come from a mapping table | OpenSSL names differ (`sha256WithRSAEncryption`) | only the mapped names are JDK-exact; unknown ones fall back to the OID |
| `KeyStore.load(stream, null)` of a PKCS#12 file skips key bags | the JDK keeps encrypted key bags and decrypts them in `getKey`; OpenSSL has no API to keep a bag encrypted | with a null store password only unencrypted certificates are loaded (as in the JDK, the integrity check is skipped) |
| PKCS#12 certificates outside the key's chain become trusted entries | `PKCS12_parse` does not expose the JDK's "trusted key usage" attribute | the JDK loads only certificates carrying it as trusted entries |
| no `X509ExtendedTrustManager` / `X509ExtendedKeyManager` | they need `SSLEngine` in their signatures | the engine calls the plain `X509TrustManager` / `X509KeyManager` methods; JSSE's extra checks for wrapped non-extended managers are not done |
| no SNI server names in `SSLParameters`, no handshake listeners, no session resumption | pgjdbc does not use them | the host name is sent as SNI by JSSE's rule (a dotted name that is not an IP literal) |
| `KeyStore.store` throws `KeyStoreException` | out of scope | key stores can be read, not written |

---

## 6. Test infrastructure

pgjdbc runs its SSL tests against the same server as everything else (`docker/postgres-server`, `SSL=yes` by
default): `ssl=on` with `certdir/server/{server.crt,server.key,root.crt}`, its `pg_hba.conf`, and databases
`hostdb`, `hostssldb`, `hostnossldb`, `certdb`, `hostsslcertdb` with `create extension sslinfo`. The suites
connect as `test` to `localhost` (the server certificate is `CN=localhost` without SAN, so `127.0.0.1` is
the "bad host name" case).

Our `docker-compose.yml` runs plain `postgres:16` without SSL. What the spike learned about reproducing
pgjdbc's server with the stock image:

- mount or copy the certificate files to a path owned by `postgres` with mode `0600` (the stock entrypoint
  refuses group/world-readable keys); with Colima, `docker cp` or a path under `$HOME`, not `/tmp`;
- pgjdbc's `pg_hba.conf` only allows local connections for user `postgres`; the init scripts run as
  `POSTGRES_USER`, so add `local all all trust` (or run init as `postgres`);
- the `test` database has no `sslinfo` (pgjdbc's tests only call `ssl_is_used()` in the five SSL databases).

Test-side items found while reading the ported suites:

- the suites are gated by `PG_SSL_TESTS_ENABLED=true` (`munitIgnore` in `SslTests`, `assumeSslTestsEnabled`
  elsewhere), certificate paths by `PG_SSL_TEST_CERT_PATH` (default `vendor/pgjdbc/certdir`);
- `SingleCertValidatingFactoryTests` reads `../certdir/goodroot.crt` relative to the working directory, as
  pgjdbc's test does from `pgjdbc/`; from the sbt test process that path does not resolve. Fix by going
  through `TestUtil.getSslTestCertPath` (a test edit: needs approval);
- `SslTests` leaves GSS combinations as `// TODO: support gss tests`, as pgjdbc only runs them with a KDC.

---

## 7. Implementation plan

Order chosen so every step compiles, links and can be tested alone.

1. **Bindings and engine**: `LibSsl`; `OpenSslSocket`, `SSLContext`, factories, `SSLParameters`,
   `SSLSession`, exceptions, the trust/key manager interfaces; `NonValidatingFactory` ported 1:1. Test:
   `SslTests` cases with `sslmode=require` (non-validating), plus the whole suite over TLS if the server
   decision in 8.1 is "SSL on the main server".
2. **Certificates and PKIX**: `CertificateFactory`, `X509Certificate`, `X500Principal`, `KeyStore` (in-memory
   and PKCS#12), `TrustManagerFactory`, `CertPathValidatorException`; port `SingleCertValidatingFactory`,
   `LibPQFactory`'s trust half, `DefaultJavaSSLFactory`. Tests: `SingleCertValidatingFactoryTests`,
   `SslTests` `verify-ca` cases.
3. **Host names**: `LdapName`/`Rdn`, `IDN`; port `PGjdbcHostnameVerifier`. Tests: `CommonNameVerifierTests`,
   `LibPQFactoryHostNameTests`, `SslTests` `verify-full`.
4. **Client keys**: `KeyFactory`, keys, callbacks, `KeyManagerFactory`, the PBE carrier; port
   `BaseX509KeyManager`, `PKCS12KeyManager`, `PEMKeyManager`, `LazyKeyManager`, `LibPQFactory`'s key half,
   `DbKeyStoreSocketFactory`, `jdbc4.LibPQFactory`. Tests: `PKCS12KeyManagerTests`, `PKCS12KeyTests`,
   `PEMKeyManagerTests`, `SslTests` client-certificate cases.
5. **Direct negotiation**: ALPN through `SSLParameters`; test against PostgreSQL 17 (`SslTests` has
   `sslNegotiation` combinations gated on the server version).
6. Audit every ported `ssl` file with the usual implement-audit loop; resolve ISS-139..ISS-177.

Estimated size: about 1,900 lines of 1:1 port and 2,500-3,500 lines of shims and bindings.

---

## 8. Decisions (user, 2026-11-18)

| Question | Decision |
|---|---|
| 8.1 where the SSL tests run | **(a) TLS on the main test server**, pgjdbc's setup; lands together with step 1 |
| 8.2 JKS files | **PKCS#12 only**; JKS file stores are a documented limitation |
| 8.3 console prompt | **report "Console is not available" for now**; pgjdbc's prompt was restored on 2026-12-23, when javalib had a console (5.7) |
| `SingleCertValidatingFactoryTests` certificate path | **may be changed** to resolve through `TestUtil.getSslTestCertPath`, as long as the tests' semantics stay the same |

The options as they were presented:

### 8.1 Where the SSL tests run

- **(a) SSL on the main test server** (pgjdbc's setup): `docker-compose.yml` gets SSL, pgjdbc's `pg_hba.conf`
  merged with ours, and the five SSL databases. With pgjdbc's default `sslmode=prefer`, **every suite then
  connects over TLS**, which is how pgjdbc's own CI runs and tests the TLS socket under all 5,500 tests.
  It must land together with step 1, because until then `prefer` against an SSL server fails inside the
  `MakeSSL` stub.
- **(b) A second server** (`postgres-ssl`, another port) used only by the SSL suites through an extra URL
  setting. The rest of the suite stays on plain TCP.

Recommendation: (a), for parity with pgjdbc and much wider coverage of the TLS code; (b) only if the slower
TLS connects make the full run noticeably longer.

### 8.2 JKS files

A `javax.net.ssl.trustStore` in JKS format (still common in JVM deployments) cannot be read. Recommendation:
accept the limitation and document it (PKCS#12 only), unless a user asks.

### 8.3 Console prompt

Outdated: Scala Native 0.5.14 has `System.console()`, and the driver uses it (5.7).

Recommendation: the `// Scala Native:` "no console" deviation. Alternative: a `java.io.Console` shim
reading `/dev/tty` with echo off (`termios`), and a one-line deviation in `ConsoleCallbackHandler` to call it
instead of `System.console()`.

---

## 9. Reproducing the spikes

```sh
docs/ssl/spike-servers.sh                       # needs docker; postgres:16 on 5433, postgres:17 on 5435
scala-cli run docs/ssl/TlsSpike.scala -- "$PWD/vendor/pgjdbc/certdir"

d=$(mktemp -d); c="$PWD/vendor/pgjdbc/certdir"  # test material for the certificate spike
openssl req -x509 -newkey rsa:2048 -nodes -keyout "$d/san.key" -out "$d/san.crt" -days 2 \
  -subj "/C=PL/O=Spike, Inc./CN=db.example.com" \
  -addext "subjectAltName=DNS:db.example.com,DNS:*.example.org,IP:127.0.0.1,IP:::1,email:x@example.com"
cat "$d/san.crt" "$c/goodroot.crt" > "$d/bundle.pem"
openssl pkcs8 -topk8 -in "$c/goodclient.key" -outform DER -v2 aes-256-cbc -passout pass:sslpwd -out "$d/v2.pk8"
openssl pkcs8 -topk8 -in "$c/goodclient.key" -outform DER -v1 PBE-MD5-DES -passout pass:sslpwd \
  -out "$d/v1md5des.pk8" -provider legacy -provider default
openssl pkcs8 -topk8 -in "$c/goodclient.key" -outform DER -nocrypt -out "$d/plain.pk8"
openssl ecparam -name prime256v1 -genkey -noout | openssl pkcs8 -topk8 -nocrypt -out "$d/ec.key"
scala-cli run docs/ssl/CertSpike.scala -- "$d" "$c"   # the Socket check needs the 5433 server

docker rm -f snjdbc-ssl-spike snjdbc-ssl17-spike
```

The spikes link `/opt/homebrew/opt/openssl@3/lib` (a `//> using nativeLinking` line); change it for
OpenSSL 4 or Linux.

---

## 10. Implementation notes (2026-11-18)

What was built, where it deviates from sections 5 - 7, and what was learned.

### 10.1 Files

| Where | What |
|---|---|
| `org/postgresql/internal/openssl/LibSsl.scala`, `LibX509.scala` | bindings (`@link("ssl")`, `@link("crypto")`); `build.sbt`'s `libcryptoLinkingOptions` is now `opensslLinkingOptions` |
| `org/postgresql/internal/openssl/OpenSslSocket.scala` | the TLS socket, its streams, `OpenSslSession`, the three callbacks (verify, client certificate, info), JSSE alert names |
| `org/postgresql/internal/openssl/OpenSslContextConfig.scala` | what `SSLContext.init` holds; `OpenSslSocketFactory`; `FailingSSLSocketFactory` (the default factory when the default context fails) |
| `org/postgresql/internal/openssl/OpenSslTrustManager.scala`, `OpenSslKeyManager.scala` | the PKIX trust manager (`X509_verify_cert`, JDK exceptions and `CertPathValidatorException` reasons) and the SunX509 key manager |
| `org/postgresql/internal/openssl/X509Support.scala`, `OpenSslX509Certificate.scala`, `KeySupport.scala`, `PbeAlgorithms.scala`, `Der.scala` | certificate parsing (read once, no native handle kept), keys, PKCS#8/#12, PBE names, a small DER reader/writer |
| `java/security/**`, `java/security/cert/**`, `java/security/spec/**`, `javax/crypto/**`, `javax/net/ssl/**`, `javax/security/auth/{callback,x500}/**` | the JDK-shaped shims of 5.5 |
| `java/net/IDN.scala`, `javax/naming/InvalidNameException.scala`, `javax/naming/ldap/{LdapName,Rdn}.scala` | written from the specification and compared against JDK 23 on 351 cases (scratch builds); the only difference is an `ArrayList` message from javalib |
| `java/nio/file/attribute/{AclEntry,AclEntryPermission,AclEntryType,AclEntryFlag}.scala` | not foreseen in 5.5: `BaseX509KeyManager`'s Windows ACL check and `PEMKeyManagerTests` reference them; javalib has only an empty `AclEntry`, which ours shadows |
| `org/postgresql/ssl/**` | the 13 files, ported 1:1 (plus the annotation on `WrappedFactory` and `DbKeyStoreSocketFactory`, 10.3) |

`X500Principal` is pure Scala (DER in and out, RFC 2253 / RFC 1779 / canonical formatting, equality on the canonical form)
rather than `X509_NAME`-based as 5.5 suggested: names built from strings (`new X500Principal("CN=root certificate,
O=PgJdbc test, ST=CA, C=US")` in the key manager tests) must compare equal to certificate issuers, and canonical
comparison in Scala does that without native state.

### 10.2 Test infrastructure as built

- `docker-compose.yml`: `ssl=on` with pgjdbc's `certdir/server` files, copied to a `postgres`-owned directory by the
  entrypoint; `docker/pg_hba.conf` is pgjdbc's plus our lines (local trust for init, explicit rejects for the SSL
  databases, then the open default); `initdb/02-ssl-databases.sh` creates the five databases with `sslinfo`.
- pgjdbc's client certificates have `CN=test` (pgjdbc's test user); our suites connect as `testuser`. `docker/pg_ident.conf`
  maps `test` to both users for `certdb` (`cert map=certmap`); `hostsslcertdb` gets a `testuser` line with
  `cert map=certmap` before pgjdbc's `md5 clientcert=verify-full` line, because PostgreSQL accepts no user map with `md5`.
- `build.sbt` sets `PG_SSL_TESTS_ENABLED=true` for the Native tests (overridable from the environment).
- `TestUtil.openDB(props)` now builds the URL from the `test.url.PGHOST`/`PGPORT`/`PGDBNAME` properties and passes
  `sslpassword` (default `sslpwd`, `PG_SSL_PASSWORD`), as pgjdbc's `TestUtil` does through `build.properties`.
- `SingleCertValidatingFactoryTests` resolves `goodroot.crt` / `badroot.crt` through `TestUtil.getSslTestCertPath`
  (decision 8).

### 10.3 Lessons

- **Reflective registration lost on incremental compilation.** `sslfactory` classes are found through Scala Native's
  reflective-instantiation registry, which the compiler plugin fills for subclasses of a type annotated with
  `@EnableReflectiveInstantiation` (here `javax.net.SocketFactory`). When `WrappedFactory`'s subclasses were recompiled
  incrementally, the plugin generated their `$scalanative$ReflectivelyInstantiate$` module but not the
  `registerInstantiatableClass` call, and `ObjectFactory` reported `ClassNotFoundException`. A clean compile fixed it
  each time. Experiments showed that repeating the annotation on `WrappedFactory` (and on `SSLSocketFactory`,
  `DbKeyStoreSocketFactory`) keeps the registration through any recompilation, so those three carry it with a
  `// Scala Native:` comment. The cause (upstream-issues/README.md 4.6b): in an incremental run scalac resolves
  `javax.net.SocketFactory` from the JDK, whose class has no annotation, instead of from our sources. Applications always
  compile against the JDK's classes, so their own `SocketFactory`, `SSLSocketFactory`, `HostnameVerifier` and
  `CallbackHandler` implementations need the annotation too (README.md, "Differences from pgjdbc"). Check with `strings X.nir | grep registerInstantiatableClass`. Linking needs no
  reference to the classes.
- **JDK 22+ always has a console.** pgjdbc's `PKCS12KeyTest.TestGoodClientP12` passes no `sslpassword`, so it passes on
  JDK 23 only because `System.console()` is non-null and reads an empty password from stdin. Here it passes because
  the test connection gets `sslpassword` like pgjdbc's other connections; without one, the "console is not available"
  error is reported when the tests run without a terminal.
- The sbt client does not show test output; read `scala-native-jdbc-postgres-tests/.native/target/test-reports/*.xml`.

