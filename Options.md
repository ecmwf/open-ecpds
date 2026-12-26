# Properties Documentation

## Table of Contents

- [Acquisition Options](#acquisition-options)
- [Alias Options](#alias-options)
- [Azure Options](#azure-options)
- [Ecauth Options](#ecauth-options)
- [Ecpds Options](#ecpds-options)
- [Ectrans Options](#ectrans-options)
- [Exec Options](#exec-options)
- [Fdb Options](#fdb-options)
- [Ftp Options](#ftp-options)
- [Ftps Options](#ftps-options)
- [Gcs Options](#gcs-options)
- [Http Options](#http-options)
- [Incoming Options](#incoming-options)
- [Master Options](#master-options)
- [Monitor Options](#monitor-options)
- [Mqtt Options](#mqtt-options)
- [Notification Options](#notification-options)
- [Portal Options](#portal-options)
- [Proxy Options](#proxy-options)
- [Retrieval Options](#retrieval-options)
- [S3 Options](#s3-options)
- [Scheduler Options](#scheduler-options)
- [Sftp Options](#sftp-options)
- [Test Options](#test-options)
- [Upload Options](#upload-options)
- [Webdav Options](#webdav-options)

## Acquisition Options

These options help fine-tune the acquisition process and are accessible via the acquisition host editor.

### acquisition.action
This option allows choosing which action to take on the selected files. The "queue" action triggers the queueing of the selected files and the "delete" action triggers the deletion of the selected files on the remote site.

### acquisition.allowSourceSizeMismatchPattern
Regex matched against the full source filename. Matching files may be downloaded even when the remote size differs from the stored/catalogue size. The remote size query still runs and the download is validated against that size when known. The recorded size is updated after successful retrieval. Does not bypass size-query errors or timeouts.

### acquisition.datedelta
When resolving the "$date" and "$dirdate" parameters in "acquisition.metadata" or "acquisition.target", this option allows applying a delta to the date. The delta can be positive, to go forward in time or negative to go backward in time.

### acquisition.dateformat
When resolving the "$date" and "$dirdate" parameters in "acquisition.metadata" or "acquisition.target", this option allows specifying which date format to use. The date format required should adhere to the format supported by Java SimpleDateFormat facility.

### acquisition.datepattern
When the "acquisition.datesource" is defined, this option allows specifying which date pattern to use for the parsing of the date.

### acquisition.datesource
When resolving the "$date" and "$dirdate" parameters in "acquisition.metadata" or "acquisition.target", this option allows specifying a source to parse the date from. If no source is specified then the current date and time is used.

### acquisition.debug
Allow requesting debug messages in the master logs related to the acquisition process for this host.

### acquisition.defaultDateFormat
When listing remote files, this parameter represents the default date format string expected by the FTP server. It defines the format in which dates are typically sent or received by the FTP server. It adheres to the format supported by the SimpleDateFormat class in Java.

### acquisition.deleteoriginal
When a new file is discovered and registered as a data transfer, allow specifying if the original file on the remote site should be deleted once successfully retrieved.

### acquisition.event
Enable the generation of an event once a new file is discovered, registered as a data transfer and successfully retrieved and disseminated (or available through the data portal), triggering a notification system push (e.g. MQTT).

### acquisition.fileage
Allow selecting files based on their age using expressions like "&gt;10d", "&lt;=5d", or "2d". When the "$age" parameter is detected, it is treated as a JavaScript expression (e.g. "$age &gt; (5*60*1000) && $age &lt; (20*24*60*60*1000)") and evaluated. The "$age" placeholder gets replaced by the file timestamp in milliseconds.

### acquisition.filesize
Allow file selection based on size using expressions such as "&gt;10kb", "&lt;=5mb", or "2096". When the "$size" parameter is detected, it is interpreted as a JavaScript expression (e.g. "$size&gt;1024 && $size&lt;1024*1024") and evaluated. The "$size" placeholder is substituted with the file size in bytes. Please note that the "b", "kb", "mb", and other extensions are not applicable within JavaScript expressions.

### acquisition.groupby
When a new file is discovered and registered as a data transfer, allow specifying a group-by name (default is "ACQ_{destination-name}_{host-identifier}").

### acquisition.interruptSlow
Terminate slow acquisition listing upon reaching the specified maximum duration in "acquisition.maximumDuration". If this option is not explicitly set, the systemwide value will be used instead.

### acquisition.lifetime
When a new file is discovered and registered as a data transfer, allow specifying a lifetime. When a data transfer has exceeded its designated lifetime, it is marked as expired and becomes unavailable for dissemination or download.

### acquisition.listMaxThreads
When "acquisition.listParallel" is enabled, specify the maximum concurrent connections allowed for listing directories.

### acquisition.listMaxWaiting
When "acquisition.listParallel" is enabled, set the upper limit for the capacity of the queue handling requests for listing directories. Attempt to add elements beyond the specified capacity will block until a listing has completed.

### acquisition.listParallel
Allow processing the listings of multiple directories specified in the directory editor simultaneously.

### acquisition.listSynchronous
When enabled, wait for the listing to complete before starting to process the output. Otherwise, the listing is processed on-the-fly as it is received from the remote site. For example, this is NOT recommended when receiving notifications from MQTT brokers, as the listing might take a long time. Disabling this option allows for accelerated processing of the listing.

### acquisition.maximumDuration
Maximum duration allowed for an acquisition listing.

### acquisition.metadata
When a new file is discovered, it is possible to associate some metadata with it. The associated value can contain the following placeholders: "$destination", "$name" (filename), "$target" (target name), "$original" (original name), "$link", "$dirdate" (primarily use date options set in the directory current line processed), "$date" (current date or date parsed through "acquisition.datesource") and "$timestamp" (in milliseconds). Multiple metadata entries can be set using a comma as a separator (e.g. "name1=value1,name2=value2").

### acquisition.noretrieval
When a new file is discovered and registered as a data transfer, allow specifying the no-retrieval flag. Enabling this flag will prevent the file from being downloaded onto the data movers. Instead, it will be accessed as needed through the source host used to discover the file.

### acquisition.onlyValidTime
This flag, when activated upon discovering a new file, determines the action in case the timestamp cannot be read or parsed successfully from the listing. When enabled, files lacking proper timestamps are discarded. If disabled, all files are selected regardless of their timestamp status. It is important to note that selecting a file with an improper timestamp will exempt it from undergoing any tests specified by the "acquisition.fileage" option.

### acquisition.payloadExtension
Allow configuring the extension used when creating a file alongside the data file upon receiving a notification.

### acquisition.priority
When a new file is discovered and registered as a data transfer, allow specifying a priority for the dissemination process.

### acquisition.recentDateFormat
When listing remote files, this parameter is related to the recent date format string expected by the FTP server. It defines the format in which recent dates (if different from "acquisition.defaultDateFormat") are sent or received by the FTP server. It also adheres to the format supported by SimpleDateFormat.

### acquisition.recordDUP
Emit a DUP operational event when acquisition ignores a discovered file because it is already registered, including concurrent duplicate registration. Disabled by default. Select Splunk and OpenTelemetry independently under System Configuration &gt; Operational Event Routing. Requeued files and files rejected for other reasons do not produce DUP. A duplicate may be reported again on each discovery.

### acquisition.regexFormat
This pattern delineates how the FTP server listing data is segmented and transformed into distinct file attributes (e.g. file name, permissions, size, timestamp). For more details, please refer to the documentation related to the FTP file entry parser within the Apache Commons Net library.

### acquisition.regexPattern
This option allows setting a regex to filter the files returned in the transfer module listing output. The files are filtered at the data mover level rather than at the master level, saving considerable network traffic when handling extensive listings. The placeholders "$date" and "$namePattern" are replaced respectively by the current date (or date parsed through "acquisition.datesource") and the original pattern specified at the end of the current path in the directory editor. Using the option "acquisition.wildcardFilter" is preferable. However, its availability is not guaranteed, as it depends on the underlying transfer module implementation and capabilities.

### acquisition.removeParameters
When processing the listing output with URLs in place of filenames, this option allows for the removal of HTTP options, including the "?" symbol and anything following it, from the filenames.

### acquisition.requeueOnFailure
Usually, when a data retrieval fails, the data transfer request is set to Failed, and the retrieval is not retried. The retrieval will only be requeued after the file is rediscovered. This behavior prevents endless retries in situations where a file is discovered but then disappears from the remote site. However, there are cases when we do want to requeue a failed data transmission. For example, if the discovery frequency is long and we don't want to wait, or when the acquisition is based on MQTT. In the case of MQTT, notifications are only sent once, meaning that if the notification fails, the data will never be rediscovered and therefore not retried.

### acquisition.requeueon
When encountering a previously registered file during discovery, enable the specification of actions to take. This involves a JavaScript expression expected to yield a boolean result. Several placeholders are accessible for use within this expression: "$size1" represents the original file size, "$size2" indicates the size from the most recent listing output, "$time1" denotes the original file timestamp, and "$time2" represents the timestamp from the latest listing (e.g. "$time2 &gt; $time1 && $size2 != $size1"). Additionally, the placeholders "$destination," "$target," and "$original" are available for use.

### acquisition.requeueonsamesize
Only used if "acquisition.requeueon" is not set and "acquisition.requeueonupdate" is enabled. This is the same as setting "acquisition.requeueon" to "$time2 &gt; $time1".

### acquisition.requeueonupdate
Only used if "acquisition.requeueon" is not set. This is the same as setting "acquisition.requeueon" to "$time2 &gt; $time1 && $size2 != $size1".

### acquisition.serverLanguageCode
When listing remote files, this parameter specifies the language code used by the FTP server. It indicates the language in which the server sends messages or information.

### acquisition.serverTimeZoneId
When listing remote files, this parameter specifies the time zone identifier used by the FTP server. It indicates the time zone in which the server operates or sends time-related information.

### acquisition.shortMonthNames
When listing remote files, this parameter represents a string containing the short names of the months. It provides an alternative way for the server to indicate month names in abbreviated form.

### acquisition.skipPostRetrievalSizeCheckPattern
Regex matched against the full source filename. Matching files are downloaded without querying the remote size or validating the downloaded length against an expected size. The actual downloaded length is recorded after successful retrieval. Transport errors still fail retrieval. Takes precedence over allowSourceSizeMismatchPattern.

### acquisition.standby
When a new file is discovered and registered as a data transfer, allow specifying if the data transfer should be in standby mode for the dissemination process.

### acquisition.systemKey
When listing remote files, this parameter refers to the system key, which is used to identify the specific configuration. It allows specifying the configuration details for a particular FTP server system.

### acquisition.target
When a new file is discovered, it is possible to set a target filename which is different from the source filename. The target filename can contain the following placeholders: "$destination", "$name" (filename), "$target" (target name), "$original" (original name), "$link", "$dirdate" (primarily use date options set in the directory current line processed), "$date" (current date or date parsed through "acquisition.datesource") and "$timestamp" (in milliseconds).

### acquisition.transferGroup
When a new file is discovered and registered as a data transfer, allow specifying a transfer group for processing the request.

### acquisition.uniqueByNameAndTime
This parameter is relevant to the creation of the key used for identifying the data file found in the listing. It is crucial, as this key serves to determine whether any duplicates of the data file are already registered. If this option is enabled and a valid timestamp is detected, it is used when searching duplicates.

### acquisition.uniqueByTargetOnly
This parameter is relevant to the creation of the key used for identifying the data file found in the listing. It is crucial, as this key serves to determine whether any duplicates of the data file are already registered. This option enables the utilization of solely the target name when searching for duplicates.

### acquisition.useSymlink
Allow specifying whether symbolic links should be considered or excluded when parsing listing output.

### acquisition.useTargetAsUniqueName
This parameter is relevant to the creation of the key used for identifying the data file found in the listing. It is crucial, as this key serves to determine whether any duplicates of the data file are already registered. If the option "acquisition.uniqueByTargetOnly" is enabled, this option allow using the target name rather than the original name when searching for duplicates.

### acquisition.wildcardFilter
Allow specifying a wildcard filter when processing the listing. This is useful to limit the number of processed files. This differs from the "acquisition.regexPattern" option, which filters the files returned by the transfer module listing. The "acquisition.wildcardFilter" allows the limitation of the number of files directly returned by the transfer module listing itself at an earlier stage. This method is preferable to using the "acquisition.regexPattern" option. However, its availability is not guaranteed, as it depends on the underlying transfer module implementation and capabilities.

## Alias Options

This option help fine-tune the aliasing process and are accessible via the destination editor.

### alias.pattern
This option filters files designated to be aliased to the target destination. Multiple parameters, separated by a comma (e.g. "param1=value1,param2=value2"), can be specified. The "pattern" and "ignore" parameters allow specifying regular expressions (regex) to respectively include or reject files based on their target names (e.g. "pattern=M(T|C|E|G)(.*),ignore=(.*).tmp"). Once the files are selected, it becomes possible to enforce new parameters such as "lifeTime" (ISO-8601 duration), "priority" (0-99), "asap" (boolean), "event" (boolean), and "delay" (ISO-8601 duration) before creating the alias. For instance: "lifeTime=P2D,priority=80,asap=yes,event=no,delay=PT15M". Various placeholders ("$name", "$path", "$parent", "$destination", and "$alias") are replaced by their respective values. Additionally, a "$date" placeholder can be specified. By default, this represents the current date in "yyyyMMdd" format, but can be adjusted using "dateformat", "datedelta", "datesource", and "datepattern" options. For example, to extract the date from the target file name (characters 2 to 12 in the "yyyyMMddHH" pattern), subtract 1 day, and display it in "MMdd" format: "dateformat=MMdd,datedelta=-1,datesource=$target[2..12],datepattern=yyyyMMddHH". In case different parameters need to be enforced based on the target, this option allows a value that spans multiple lines. Each line follows this format: "({operator} target) {parameters}". The {operator} can be "==", "!=", ".=", or "=.", and the parameters are a comma-separated list as described above. When the "==" operator is used, if the target is enclosed by "{}", it is considered a regex pattern. For example, the first line might be: "(== {(.*).dat}) lifeTime=P2D,priority=80,asap=yes,event=no,delay=PT15M,target=/tmp/$target".

## Azure Options

These options help fine-tune the azure transfer module and are accessible via the host editor.

### azure.authorityHost
Allow specifying the Microsoft Entra ID login endpoint to use with a service principal (see "azure.tenantId"), for example "https://login.microsoftonline.us" for a sovereign cloud. When empty, the public cloud endpoint is used.

### azure.blockSize
Allow specifying the maximum size of data chunks to be transferred in parallel

### azure.chunkSize
Size of each block read from the input stream during upload. Controls memory usage and upload speed: larger values increase throughput but use more memory, while smaller values reduce memory usage but may slow down transfers. A value of zero forces a full download of the file into memory (default).

### azure.clientCertificate
Allow specifying the path, on the data mover, of a PEM (private key and certificate) or PFX/PKCS12 (".pfx", ".p12") file used instead of a client secret to authenticate the service principal (see "azure.tenantId"). The Host login is the application (client) ID. The Host password, if any, is the password of the PFX file.

### azure.containerName
Allow specifying the container name for the Azure account. These containers act as a way to group blobs together, somewhat similar to folders in a file system, but without the hierarchical structure.

### azure.ftpgroup
Allow forcing a group name in the listing output. Default group name is the login name. 

### azure.ftpuser
Allow forcing a user name in the listing output. Default user name is the login name.

### azure.ignoreCheck
By default, after a push, the size of the remote file is retrieved to verify its match with the size of the original file. It also compares the MD5, if available, at both ends (locally available if "azure.useMD5" is set). Enabling this flag bypasses these checks.

### azure.ignoreDelete
If a blob with the same name already exists before data push, it is deleted by default before initiating the transmission. Enabling this flag prevents this deletion from occurring.

### azure.mkContainer
Allow creating missing containers when pushing data. This requires specific permissions.

### azure.multipartSize
When the file size is predetermined and exceeds this specified value, a multipart upload is initiated. If the file size is not known in advance (e.g. due to on-the-fly compression), a multipart upload is always performed.

### azure.numBuffers
Allow specifying the maximum number of concurrent operations allowed during a parallel transfer operation.

### azure.overwrite
Enable the option to force overwrite of existing files when pushing data.

### azure.port
Allow specifying the port number of the remote Azure endpoint to connect to.

### azure.region
Allow specifying an optional Azure region used to place the host approximately on maps. It does not change the storage endpoint.

### azure.sasSubscriptionKey
This is the key to include in the HTTP requests to access the APIs.

### azure.sasUrl
This is a secure URL that grants limited access to resources in an Azure storage account without exposing the account keys. This access is controlled through the SAS token appended to the URL, which specifies permissions and duration for which access is granted.

### azure.scheme
Allow specifying the scheme when connecting to the endpoint.

### azure.tenantId
Allow specifying the directory (tenant) ID of a Microsoft Entra ID application. When set, the module authenticates as this service principal and ignores the Shared Key, SAS token and Managed Identity settings. The Host login is the application (client) ID and the Host password is its client secret (or use "azure.clientCertificate").

### azure.url
Allow specifying an alternative URL to connect to the endpoint. By default, the URL is constructed using the "azure.scheme", "azure.port" options and hostname field (scheme://hostname:port).

### azure.useMD5
Enable the request for processing the MD5 checksum during data transmission. If the MD5 is available at both ends and the "azure.ignoreCheck" option is not set, the local MD5 is compared with the remote MD5 after transmission.

### azure.userAssignedClientId
This is the client ID of the user-assigned managed identity.

## Ecauth Options

These options help fine-tune the ecauth transfer module and are accessible via the host editor.

### ecauth.chmodOnCopy
Allow specifying the octal permission mode (default "640") applied to a file after a copy done on the remote system. Not used when "ecauth.copyCmd" is set.

### ecauth.cipher
Allow specifying the SSH cipher algorithm(s) to negotiate (e.g. "aes128-ctr"). By default the SSH library chooses.

### ecauth.compression
Allow specifying the SSH compression algorithm (e.g. "zlib"). By default no compression is used.

### ecauth.connectTimeOut
Allow specifying the maximum time to open the SSH connection. The default is 30 seconds.

### ecauth.copyCmd
Allow specifying the shell command run on the remote system to copy a file on the remote system itself (used with "ectrans.putHandler"). The placeholders $uid (the login), $source, $temp (temporary file) and $target are replaced, e.g. "sudo ecpds-cp $uid $source $temp $target 600". When not set, the "ecauth" copy, move and chmod commands are used.

### ecauth.cwd
Allow specifying the remote directory prepended to every file name. When not set, the Host directory is used.

### ecauth.execCmd
Allow specifying a shell command executed on the remote host after each transfer.

### ecauth.execCode
Allow specifying the exit code expected from "ecauth.execCmd" (default 0). Any other exit code is treated as an error.

### ecauth.fingerPrint
Allow specifying the expected fingerprint of the SSH host key. The connection is refused if the key of the server does not match. When not set, any host key is accepted.

### ecauth.hostList
Allow specifying the target host names to use instead of the Host name. Either a comma-separated list (a range such as "node-[001-004].example.com" is expanded) or one or more rules per line in the form "(== key) host1,host2" (operators "==", "!=", ".=" and "=."). One host of the list is chosen at random for each session. When nothing matches, the Host name is used.

### ecauth.ignoreCheck
When set to true (default), the size of the uploaded file is not verified. When set to false, the size on the remote system is compared with the number of bytes sent.

### ecauth.ignoreMkdirsCmdErrors
When enabled, a non-zero exit code returned by "ecauth.preMkdirsCmd" or "ecauth.postMkdirsCmd" is ignored. Disabled by default.

### ecauth.keepAlive
Allow specifying how long an idle session is kept in a cache for reuse by the next transfer (e.g. "30s"). 0 (default) disables the cache.

### ecauth.listOptions
defines how directory listings are displayed. Options a, L, t, and r can be combined to include hidden files, follow links, sort by modification time, or reverse the order. If no options are set, a standard listing is used.

### ecauth.listenAddress
Allow specifying the local IP address of the data mover to bind the SSH connection to. When not set, the operating system chooses it.

### ecauth.mkdirs
When enabled, the remote directories that do not exist yet are created. Disabled by default.

### ecauth.mkdirsCmdIndex
Allow selecting the path components for which "ecauth.preMkdirsCmd" and "ecauth.postMkdirsCmd" are run. A positive value N selects the first N components, a negative value -N the last N components and 0 (default) none.

### ecauth.mksuffix
When enabled, a temporary suffix made of a dot and three random characters is used instead of "ecauth.suffix". Disabled by default.

### ecauth.pass
Allow specifying the password of the ECauth service account. It is required for Telnet.

### ecauth.passPhrase
Allow specifying the passphrase of the private key when it is encrypted.

### ecauth.port
Allow specifying the port of the remote system. The default is 22 for SSH and 23 for Telnet.

### ecauth.postMkdirsCmd
Allow specifying the shell command(s) executed after creating directories.

### ecauth.preMkdirsCmd
Allow specifying the shell command(s) executed before creating directories.

### ecauth.prefix
Allow specifying the text added before the file name to build the temporary name used when "ecauth.usetmp" is enabled.

### ecauth.privateKey
Allow specifying an inline PEM private key for public-key authentication (alternative to "ecauth.privateKeyFile").

### ecauth.privateKeyFile
Allow specifying the path, on the data mover, of a PEM private key file for public-key authentication.

### ecauth.protocol
Allow selecting the transport protocol: "ssh" (default, port 22) or "telnet" (port 23).

### ecauth.proxyList
Allow specifying the address "hostname:port" that the remote system must use to reach the data channel of the data mover (for example a proxy in front of the data mover). Same list and rule format as "ecauth.hostList".

### ecauth.resolveIP
When enabled (default), the host name is resolved to an address and back to its main DNS name before connecting, so that an alias is replaced by the main name.

### ecauth.serverAliveCountMax
Allow specifying the number of unanswered keep-alive messages after which the SSH session is considered dead. Used with "ecauth.serverAliveInterval".

### ecauth.serverAliveInterval
Allow specifying the interval at which an SSH keep-alive message is sent on an idle connection (e.g. "60s"). When not set, none is sent.

### ecauth.sessionTimeOut
Allow specifying the maximum time to wait for data from the remote system on the session (socket read timeout). When not set, no timeout is applied.

### ecauth.suffix
Allow specifying the text added after the file name to build the temporary name used when "ecauth.usetmp" is enabled. When both "ecauth.prefix" and "ecauth.suffix" are empty, ".tmp" is used.

### ecauth.useNoop
Allow specifying the interval at which NOOP commands are sent on a cached idle session to keep it open (e.g. "30s"). 0 (default) disables it. Only useful with "ecauth.keepAlive".

### ecauth.usemget
When enabled, the files of an index are retrieved with one "mget" command instead of one "get" per file. Disabled by default.

### ecauth.user
Allow specifying the user name of the ECauth service account used to open the session. The default comes from the configuration ("ecauth" when it has no value).

### ecauth.usetmp
When enabled, the file is uploaded to a temporary name (file name with "ecauth.prefix" and "ecauth.suffix") and renamed when the upload is complete. Disabled by default.

## Ecpds Options

These options help fine-tune the allocation of data movers for various activities and are accessible via the host editor.

### ecpds.moverListForBackup
Allow selecting the list of data movers to use when backing up a destination. This option accepts a value spanning multiple lines. Each line follows this format: "({operator} transferGroupName) {moversList}". The {operator} can be "==", "!=", ".=", or "=.", and the moversList is a comma-separated list of data movers. For example, the first line might be: "(== internet) ecpds-dm1,ecpds-dm2".

### ecpds.moverListForProcessing
Allow selecting the list of data movers to use when disseminating, retrieving (acquisition) and generating network reports. This option accepts a value spanning multiple lines. Each line follows this format: "({operator} transferGroupName) {moversList}". The {operator} can be "==", "!=", ".=", or "=.", and the moversList is a comma-separated list of data movers. For example, the first line might be: "(== internet) ecpds-dm1,ecpds-dm2".

### ecpds.moverListForSource
Allow selecting the list of data movers to use when downloading source files. This option accepts a value spanning multiple lines. Each line follows this format: "({operator} transferGroupName) {moversList}". The {operator} can be "==", "!=", ".=", or "=.", and the moversList is a comma-separated list of data movers. For example, the first line might be: "(== internet) ecpds-dm1,ecpds-dm2".

## Ectrans Options

These options help fine-tune the processing of the selected transfer module and are accessible via the host editor.

### ectrans.buffInputSize
When ECtrans reads the input stream, this option allows for the setup of a buffer. The use of a buffer optimizes data transfer, enhances efficiency, and ensures smoother communication within a system, particularly when there are differences in processing speeds between streams.

### ectrans.buffOutputSize
When ECtrans write to the output stream, this option allows for the setup of a buffer. The use of a buffer optimizes data transfer, enhances efficiency, and ensures smoother communication within a system, particularly when there are differences in processing speeds between streams.

### ectrans.checkfiltersize
If the data file is already compressed, this option allows configuration for handling cases where the compressed file size exceeds that of the original file. Such instances may occur due to certain compression algorithms generating larger files based on the file's content. When enabled (default setting), if a compressed file is larger than the original, the original file is utilized. Consequently, this results in disseminating the original file without the compression extension.

### ectrans.checksumAlgorithm
When "ectrans.createChecksum" is enabled, this option selects the algorithm used to compute the checksum on the fly during dissemination. Supported values are "MD5" (default), "SHA-1", "SHA-256", "CRC32" and "Adler32". The resulting checksum value is passed to the underlying transfer module unchanged (e.g. for FTP/FTPS/SFTP it is written to a sidecar file whose extension is derived automatically from the algorithm, or overridden with "ectrans.checksumExt").

### ectrans.checksumExt
Allow overriding the extension used for the checksum sidecar file written by the transfer module (e.g. ".sha256"), regardless of the algorithm selected with "ectrans.checksumAlgorithm". When not set, the module's "md5Ext" option is used if the algorithm is "MD5" and that option is set; otherwise, a suitable extension is derived automatically from the configured algorithm (e.g. ".md5", ".sha1", ".sha256", ".crc32", ".adler32").

### ectrans.closeAsynchronous
This option enables the asynchronous closure of the transfer module once the data transfer has completed, which accelerates dissemination, especially under heavy loads on target hosts where closing streams might take some time. However, it's important to note a potential issue: if there's a failure during the closure process, indicating a problem on the remote host, the transfer scheduler remains unaware of this failure, and the file isn't requeued. This behaviour depends on the underlying transfer module.

### ectrans.closeTimeOut
Allow specifying a timeout duration for processing the closure of the underlying transfer module.

### ectrans.connectTimeOut
Allow specifying a timeout duration for processing the connection to the remote site by the underlying transfer module.

### ectrans.createChecksum
If this option is enabled and no checksum has already been generated, then a checksum is computed on the fly during the file dissemination, using the algorithm selected with "ectrans.checksumAlgorithm" (MD5 by default). If the checksum is computed then it is passed to the underlying transfer module which can be configured to make some use of it.

### ectrans.debug
Allow requesting debug messages in the data mover logs related to the transfer module activity for this host.

### ectrans.delTimeOut
Allow specifying a timeout duration for processing the removal of a file on the remote site by the underlying transfer module.

### ectrans.filterInputStream
Allow specifying one or more filters (separated by commas or semicolons) used to decompress the input retrieved from the source: "lzma", "zip", "gzip", "lbzip2", "lz4", "snappy" or "zstd". "lbzip2" and "zstd" use external commands defined in the configuration.

### ectrans.filterMinimumSize
When compression is enabled, this option allows for the provision of a minimum size to filter which files should undergo compression.

### ectrans.filterpattern
When compression is enabled, this option allows specifying a regex pattern to filter which files should undergo compression. The pattern is applied to the original filenames, not to the target names. This design ensures that compression applies to the data file itself, regardless of the destinations that may share or reference it (for example, through destination aliases).

### ectrans.getHandler
When defined, allow delegating the data retrieval to an external module running in a spawn process in the underlying operating system. If this option is enabled then the "ectrans.getHandlerCmd" option is required.

### ectrans.getHandlerAck
When data retrieval is delegated to an external module, this option enables the specification of the expected acknowledgment from the last line of the output stream. If the received string does not match the expected acknowledgment, a failure is signaled to the transfer scheduler.

### ectrans.getHandlerCmd
When "ectrans.getHandler" is enabled, this option provides the command line for execution in the external process, with available placeholders such as "$source" and "$target" that can be used within the provided string. Once the external process initiates, it attempts to extract the transfer progress as a percentage from the output, typically ending in the format "XX.XX%" (e.g. "progress: 12.98%"), thereby updating the transfer scheduler. If the "ectrans.getHandlerAck" option is defined, it endeavors to acquire it from the last line of the process output.

### ectrans.getHandlerExitCode
When data retrieval is handed over to an external module, this option allows for specifying the anticipated exit code from the underlying process. If the received exit code does not match the expected one, it triggers a failure signal to the transfer scheduler.

### ectrans.getTimeOut
Allow specifying a timeout duration for processing the retrieval of a file from the remote site by the underlying transfer module.

### ectrans.hostSelector
Allow selecting an alternative host-name or IP to use when connecting to the remote site. This option accepts a value spanning multiple lines. Each line follows this format: "({key} {operator} {value}) {host-name or IP}". The {operator} can be "==", "!=", ".=", or "=.". For example, a line might be: "($host == 127.0.0.1) localhost". Placeholders such as "$mover", "$host", "$network" and "$group" can be used within the provided string. If no match is found a default value can be provided in the first line (e.g. if the first line is "$host" and no match is found then the default host-name is used).

### ectrans.initialInputFilter
Set by the Data Mover, do not set it. The input filter in effect for the file being transferred; a filtered input is never retrieved in chunks.

### ectrans.initialInputMd5
Reserved. It is not set at present; do not set it.

### ectrans.initialInputSize
Set by the Data Mover, do not set it. The size in bytes of the file before filtering.

### ectrans.lastupdate
Set by the Master, do not set it. The time, in milliseconds since the epoch, of the last change of the Host data; it is used to detect that two people edited the same Host at the same time.

### ectrans.listTimeOut
Allow specifying a timeout duration for processing the listing of files on the remote site by the underlying transfer module.

### ectrans.location
Allow specifying the location metadata when sending notifications (this parameter can be resolved in the event script or host JavaScript options with the placeholder "$location"). The placeholders "$filename", "$movername", "$datafileid", "$datafileuuid", "$datatransferid", "$datatransferuuid", "$uuid" and "$version" can be used within the provided location string.

### ectrans.mkdirTimeOut
Allow specifying a timeout duration for processing the creation of a directory on the remote site by the underlying transfer module.

### ectrans.moveTimeOut
Allow specifying a timeout duration for processing the moving of a file on the remote site by the underlying transfer module.

### ectrans.multipleInputStream
When processing data retrieval via index files and "ectrans.usemget" is disabled, this option allow configuring the multiple input streams. The parameters are "retryCount" (default 1), "retryFrequency" (default 1000), "useCache" (default false), "cacheSize" (655360 bytes) and "queueSize" (default 3). For example "retryCount=2,queueSize=4,useCache=yes".

### ectrans.notifyAuth
Allow authenticating with an external notification service before publishing a notification (e.g. via "ectrans.notifyPublish"). This option requires three parameters: "url" (the notification service address, e.g. "mqtt://host:1883"), "name" (the user name) and "password" (the password). All three parameters are mandatory; if any is missing the notification is not sent. For example "url=mqtt://localhost:1883;name=ecpds;password=secret".

### ectrans.notifyPost
Allow specifying a JavaScript snippet executed after the transfer has completed successfully. The connect-option placeholders are resolved before execution.

### ectrans.notifyPre
Allow specifying a JavaScript snippet executed before the transfer starts, once the connection is established. The connect-option placeholders are resolved before execution.

### ectrans.notifyPublish
When "ectrans.notifyAuth" is configured, this option allows publishing a notification once the data transmission is complete. The parameters are "url" (or its alias "payload"), "key" (or its alias "topic"), "value" (or its alias "metadata") and "lifetime" (in milliseconds, for how long the notification remains valid). The notification is only sent if "url"/"payload", "key"/"topic" and "value"/"metadata" are all provided. For example "topic=ecpds/gts/0000;payload=https://ecpds.ecmwf.int/data/gts/FGTER.bin;metadata=filename=FGTER.bin,metatime=0000;lifetime=4505".

### ectrans.plugBuffSize
When ECtrans is connecting the input and output streams, this option allows for the setup of a buffer. The use of buffers between input and output streams helps optimize data transfer, improves efficiency, and ensures smoother communication between different parts of a system, reducing the impact of differences in processing speeds between streams.

### ectrans.plugDoFlush
When ECtrans is connecting the input and output streams, this option allows for forcing a flush between each write. If the underlying host is a dissemination host and there is compression on-the-fly, then the flush is always performed.

### ectrans.plugReadFully
When ECtrans connects the input and output streams, this option enables the forcing of reading until the buffer is full or the input stream reaches its end.

### ectrans.putHandler
When defined, allow delegating the data dissemination to an external module running in a spawn process in the underlying operating system (if "ectrans.putHandlerCmd" is defined) or using the "copy" feature supported by some transfer modules.

### ectrans.putHandlerAck
When data dissemination is delegated to an external module ("ectrans.putHandlerCmd"), this option enables the specification of the expected acknowledgment from the last line of the output stream. If the received string does not match the expected acknowledgment, a failure is signaled to the transfer scheduler.

### ectrans.putHandlerCmd
When "ectrans.putHandler" is enabled, this option provides the command line for execution in the external process, with available placeholders such as "$source" and "$target" that can be used within the provided string. Once the external process initiates, it attempts to extract the transfer progress as a percentage from the output, typically ending in the format "XX.XX%" (e.g. "progress: 12.98%"), thereby updating the transfer scheduler. If the "ectrans.putHandlerAck" option is defined, it endeavors to acquire it from the last line of the process output.

### ectrans.putHandlerExitCode
When data file dissemination is handed over to an external module ("ectrans.putHandlerCmd"), this option allows for specifying the anticipated exit code from the underlying process. If the received exit code does not match the expected one, it triggers a failure signal to the transfer scheduler.

### ectrans.putMonitoredInputDelta
Allow activating a debug in the data mover logs displaying the number of bytes already disseminated through this host. A new entry is displayed every time the duration defined in this parameters has passed.

### ectrans.putTimeOut
Allow specifying a timeout duration for processing the pushing of a file to the remote site by the underlying transfer module.

### ectrans.retryCount
Allow defining an internal retry mechanism when connecting to the remote site. This mechanism is not triggering an exception to the transfer scheduler unless the number of retries is exhausted and the connection is still not successful.

### ectrans.retryFrequency
If the internal retry mechanism is activated (positive "ectrans.retryCount") then this option allow setting a delay between retries.

### ectrans.rmdirTimeOut
Allow specifying a timeout duration for processing the removal of a directory from the remote site by the underlying transfer module.

### ectrans.sharedConnectionLimit
For Acquisition and Dissemination Hosts, share Max Connections across all Destinations using this Host record. Disabled by default: Max Connections applies separately to each Destination. Destination Max Connections still applies. Counts scheduled file retrievals/uploads, not directory listings, probes or idle pooled sockets. Negative Max Connections means unlimited; zero prevents new transfers. Lowering a limit does not interrupt running transfers.

### ectrans.sizeTimeOut
Allow specifying a timeout duration for getting the size of a file from the remote site by the underlying transfer module.

### ectrans.soMaxPacingRate
Maximum transmit rate in bytes per second for the socket. TCP pacing is good for flows having idle times, as the congestion window permits TCP stack to queue a possibly large number of packets.

### ectrans.socketStatistics
When enabled, it allows gathering socket statistics for each individual data transfer pushed (dissemination), such as the number of TCP packets retransmitted. When a connection spool is configured (e.g. in the FTP module), this option is automatically disabled.

### ectrans.streamTimeout
Allow specifying a timeout duration for streaming a file to the remote site by the underlying transfer module. This is different from the "ectrans.putTimeOut" which is taking into account the protocol overhead on top of the streaming.

### ectrans.supportFilter
When the remote server is a DissFTP server, enabling this option allows for on-the-fly decompression at the remote end during dissemination.

### ectrans.tcpCongestionControl
Enable the ability to specify an alternative congestion control algorithm when creating sockets. The selected algorithm must be available on the underlying operating system where the data mover is running (e.g. "bbr", "cubic" or "reno").

### ectrans.tcpKeepAlive
When enabled, it allows for periodically checking if the connection to the receiver is still alive. This helps detect and manage situations where one end of a TCP connection becomes unreachable or unresponsive due to network issues, hardware failures, or crashes.

### ectrans.tcpKeepAliveInterval
The interval between subsequential keepalive probes, regardless of what the connection has exchanged in the meantime.

### ectrans.tcpKeepAliveProbes
The number of unacknowledged probes to send before considering the connection dead and notifying the application layer.

### ectrans.tcpKeepAliveTime
The interval between the last data packet sent (simple ACKs are not considered data) and the first keepalive probe; after the connection is marked to need keepalive, this counter is not used any further.

### ectrans.tcpLingerEnable
Indicate whether linger is enable.

### ectrans.tcpLingerTime
The amount of time, in seconds, the socket should linger before closing.

### ectrans.tcpMaxSegment
Maximum amount of data that can be sent in a single TCP segment.

### ectrans.tcpNoDelay
When enabled, it disables the Nagle algorithm, which is responsible for delaying the transmission of small packets in order to optimize network utilization.

### ectrans.tcpQuickAck
When enabled, the TCP stack sends immediate acknowledgment for incoming data without waiting for the delayed acknowledgment timer.

### ectrans.tcpTimeStamp
Enables or disables the use of timestamps in TCP packets.

### ectrans.tcpUserTimeout
Maximum amount of time, in milliseconds, that transmitted data may remain unacknowledged before an error is returned.

### ectrans.tcpWindowClamp
Bound the size of the advertised window to this value

### ectrans.trace
Set what the transfer module records about each delivery attempt, for diagnosis: protocol versions, negotiated algorithms, authentication methods tried, the steps with their timing, how the attempt ended and the socket statistics. "off" records nothing, "failures" (the default) records the failed attempts only and "all" records every attempt (use it for a host under investigation). It applies to the SFTP, FTP, FTPS, S3, HTTP, WebDAV, GCS, Azure, FDB, Exec and ECauth modules. The trace never holds a password or a key. It is shown on the Data Transfer page of the Monitor, returned by the "ecpds_get_delivery_trace" MCP and REST tool, and kept for 14 days.

### ectrans.usednsname
Enabling this option allows bypassing DNS resolution at the application level and instead passing the hostname verbatim to the transfer module. By default, the system resolves the hostname to an IP address before initiating the transfer, and the resulting IP is passed to the module. However, in some scenarios, it may be necessary to provide the DNS name directly. For example, when the target system uses dynamic DNS (DDNS), the hostname always points to the current IP, which may change over time. Additionally, some transfer modules perform their own DNS resolution or rely on the original hostname for certificate validation, virtual hosting, or routing decisions. In such cases, using the DNS name rather than a resolved IP address ensures compatibility and flexibility.

### ectrans.usemget
When processing data retrieval via index files, enabling this option allows for managing the data retrieval directly through the transfer module (optimization supported by the ECauth module). By default, ECtrans retrieves the list of files in the index, and each file is retrieved at the ECtrans level.

## Exec Options

These options help fine-tune the exec transfer module and are accessible via the host editor.

### exec.returnCode
Allow setting the expected exit code of the script started with the "script" option specified in the ECaccess Gateway configuration file. If the exit code is different from the one specified in this parameter then the transmission is tagged as failed. This option is only used in the "synchronous" mode (see the table below), otherwise the script is started in the background and ECtrans does not wait for the exit code to return.

## Fdb Options

These options configure the FDB remote transfer module and are accessible via the host editor.

### fdb.connections
Specify the number of FDB remote protocol connections to negotiate: 1 uses a single connection; 2 enables dual-connection mode. This controls connection mode, not the number of FDB catalogue or store endpoints. The client advertises this fixed preference and rejects a server mode that cannot accept it.

### fdb.expectedKeys
Optional JSON array of complete canonical field-key objects. For one IFS Open Data surface 2-metre-temperature field, Host property syntax is fdb.expectedKeys="[{"class":"od","expver":"0001","stream":"oper","date":"20261205","time":"0000","domain":"g","type":"fc","levtype":"sfc","step":"6","param":"167"}]". Match the Directory selection to this field and use a date available in your FDB. Include every returned field keyword as a string; other schemas may require different keys. Use literal JSON structural quotes, not backslash-escaped structural quotes; within JSON string values escape quotes and backslashes as JSON requires. Acquisition succeeds only when the returned keys exactly match this set without duplicates. Applies to every selection for this Host; empty means no completeness check. This compares observed metadata, not a transactional snapshot or field contents.

### fdb.expectedKeysBySelection
Optional JSON object mapping exact Directory selection text or @name to a nonempty array of complete canonical field-key objects. Each entry overrides fdb.expectedKeys for that selection; other selections keep the Host-wide setting. Objects contain string values and must match all returned keys without duplicates. At most 1000 selections and 10000 expected keys per selection; this is a metadata completeness check, not a snapshot.

### fdb.maxFields
Maximum raw fields returned by one FDB List or Inspect, from 1 to 1000000, default 10000. The bound applies before duplicate filtering and to fresh verification connections. Increase only with sufficient Mover memory and staging capacity; each selection retains field descriptors in memory.

### fdb.maxStagingSize
Required positive maximum size per staged FDB GET or PUT, for example 10GB; configure it explicitly for each Host. Missing, zero and invalid values are rejected before connecting. Concurrent transfers can consume the sum of their individual limits; configure filesystem quotas separately. A successful GET staging file is deleted when its returned stream is closed, even if the module has already closed.

### fdb.port
Specify the FDB catalogue port. The Host name or fdb:// location supplies the catalogue host; this port is used when the location omits a port.

### fdb.requests
Optional JSON object mapping selection names to complete FDB request strings, for example {"cycle":"class=ea,expver=1,date=20261205,time=00,param=167"}. Put @cycle on a Directory line to acquire that selection. Names contain 1 to 64 letters, digits, underscores or hyphens and start with a letter or digit. Requests contain at most 65536 UTF-8 bytes. Generated source names include a digest of the request; queued retrieval fails if the named request has changed. Directory scripts can return @name lines. Named requests are literal text; Directory date substitutions do not expand their contents.

### fdb.retrievalThreads
Number of independent FDB clients used to download a selection's fields, from 1 to 8, default 1. Parallel downloads assemble fields in the original Inspect order, retain size and descriptor checks, and share the per-transfer staging limit. Additional clients increase catalogue/store connections; choose a value appropriate for server capacity. Requests are not partitioned or regridded.

### fdb.timeout
Specify the FDB operation timeout. It must be positive and no greater than five minutes.

## Ftp Options

These options help fine-tune the ftps transfer module and are accessible via the host editor.

### ftp.commTimeOut
Enable/disable a timeout when opening the control channel. The value must be &gt; 0. A timeout of zero is interpreted as an infinite timeout.

### ftp.cwd
Allow changing directory just after the login (a "cd" command is issued with the specified directory).

### ftp.dataAlive
Only applicable with DissFTP remote servers. Requests a persistent data channel to be maintained across consecutive transfers.

### ftp.dataTimeOut
Enable/disable a timeout when reading from the data channel. The value must be &gt; 0. A timeout of zero is interpreted as an infinite timeout.

### ftp.deleteOnRename
If set, the FTP client tries to delete the target file before doing a rename (e.g. when using temporary file names with the "ftp.usetmp" option).

### ftp.extended
Its use is required when connecting to a remote IPv6 server (EPSV/EPRT commands are issued instead of PASV/PORT commands when opening data channels).

### ftp.ftpLike
If the remote FTP server exclusively supports NLIST, tries to gather the required information to build a similar output to what would be obtained from a LIST.

### ftp.ftpgroup
When "ftp.ftpLike" option is selected allow forcing a group name in the listing output. Default group name is the login name. 

### ftp.ftpuser
When "ftp.ftpLike" option is selected allow forcing a user name in the listing output. Default user name is the login name.

### ftp.ignoreCheck
If set, the remote size of the file is not checked after an upload has been completed. If not set, the remote size of the uploaded file is checked and compared against the size of the source file.

### ftp.ignoreDelete
If not set, the FTP client tries to delete the target file before the upload is processed.

### ftp.ignoreMkdirsCmdErrors
If set, ignore any error occurring during the execution of the command specified in "ftp.preMkdirsCmd" or "ftp.postMkdirsCmd".

### ftp.keepAlive
Allow keeping FTP control connections alive in a pool. If the connection is unused for longer than the duration specified by this option then the connection is closed and removed from the pool. A duration of zero is interpreted as no pooling. Activating this option automatically disables socket statistics collection.

### ftp.keepControlConnectionAlive
If set, the FTP client will keep sending NOOPS commands through the control channel while waiting for a data transmission to complete. This proves beneficial during prolonged transfers, preventing control channel blockages caused by some firewalls.

### ftp.listenAddress
Allow specifying the listen address used by the FTP client (e.g. when waiting for an incoming data connection). By default, the system will pick up a valid local address. A value of "0.0.0.0" will cause the binding of all the valid network interfaces.

### ftp.login
Allow setting the login while logging into the remote FTP server. This is overwriting the login set through the interface.

### ftp.lowPort
Allow forcing the FTP client to bind a privileged port (500 &lt;= N &lt;= 1023) instead of an unprivileged port (N &gt; 1023) when using the Active FTP mode.

### ftp.md5Ext
Configure the extension used for the checksum sidecar file when requesting a checksum with "ectrans.createChecksum". Only applied when "ectrans.checksumAlgorithm" is "MD5" (the default) and "ectrans.checksumExt" is not set; for other algorithms, use "ectrans.checksumExt" instead, or leave both unset to use the algorithm's default extension (e.g. ".sha256").

### ftp.mkdirs
Allow creating the directory named by the target pathname, including any necessary but non-existent parent directories.

### ftp.mkdirsCmdIndex
When using the "ftp.preMkdirsCmd" and "ftp.postMkdirsCmd" options, this index allow selecting the directories for which a command should be triggered. For example, if the directory is "/home/uid/test/data/out/bin", an index of 3 will make sure the FTP client start the "preMkdirsCmd" and/or "postMkdirsCmd" commands for the "home", "uid" and "test" directories. If the index is negative then the selection start from the end of the path instead of the beginning. In the previous example it would make sure the FTP client start the "preMkdirsCmd" and/or "postMkdirsCmd" commands for the "data", "out" and "bin" directories. Please note that the full path is taken into account as defined in the directory field. To define a home directory that should not be taken into account in this process, it should be defined through the "ftp.cwd" option.

### ftp.mksuffix
If set, the FTP client will generate a random suffix for the "ftp.usetmp" option with 3 characters (e.g. ".3te"). If this option is used then the "ftp.prefix" and "ftp.suffix" options are ignored. The "ftp.usesuffix" option can be used to customize the created suffix.

### ftp.nopassword
Some FTP servers may not allow the provision of a password during login. This option allow bypassing the PASS command in such cases.

### ftp.parallelStreams
Only applicable with DissFTP remote servers. Allow setting the number of parallel data channels when processing an upload or a retrieval.

### ftp.passive
Allow selecting the Passive or Active FTP mode. In Passive mode, the FTP client initiates both connections to the server, solving the problem of firewalls filtering the incoming data port connection to the client from the server. In Active mode, the FTP client connects from a random unprivileged port (N &gt; 1023) to the FTP server command PORT, usually port 21. Then, the client starts listening to port N+1 and sends the FTP command PORT N+1 to the FTP server. The server will then connect back to the client specified data port from its local data port, which is usually port 20.

### ftp.password
Allow setting the password while logging into the remote FTP server. This is overwriting the password set through the interface.

### ftp.port
Allow specifying the port number of the remote FTP server to connect to (used to open the control channel).

### ftp.portTimeOut
Enable/disable a timeout when opening the data channel specified by a PORT command. The value must be &gt; 0. A timeout of zero is interpreted as an infinite timeout.

### ftp.postConnectCmd
Allow issuing an FTP command on the remote FTP server right after the control connection is established (multiple commands can be specified using the semi columns separator).

### ftp.postGetCmd
Allow issuing an FTP command on the remote FTP server right after getting a file (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file which was just retrieved.

### ftp.postMkdirsCmd
Allow issuing an FTP command on the remote FTP server right after creating a directory (multiple commands can be specified using the semi columns separator). The parameter "$dirname" can be introduced in the commands and it gives the name of the directory just created (including all the parent directories). The parameter "$uid" can also be introduced, and it gives the login name. Example: ftp.postMkdirsCmd="SITE CHMOD 0755 $dirname".

### ftp.postPutCmd
Allow issuing an FTP command on the remote FTP server right after putting a file (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file which was just uploaded. If the "ftp.usetmp" option is used then it will give the temporary name. Example: ftp.postPutCmd="SITE CHMOD 0644 $filename".

### ftp.preCloseCmd
Allow issuing an FTP command on the remote FTP server right before closing the control connection (multiple commands can be specified using the semi columns separator).

### ftp.preGetCmd
Allow issuing an FTP command on the remote FTP server right before getting a file (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file which is going to be downloaded.

### ftp.preMkdirsCmd
Allow issuing an FTP command on the remote FTP server right before creating a directory (multiple commands can be specified using the semi columns separator). The parameter "$dirname" can be introduced in the commands and it gives the name of the directory to create (including all the parent directories). The parameter "$uid" can also be introduced, and it gives the login name.

### ftp.prePutCmd
Allow issuing an FTP command on the remote FTP server right before putting a file (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file which is going to be uploaded.

### ftp.prefix
When using the "ftp.usetmp" option, this option allow setting the prefix to use for the temporary file name (e.g. ".").

### ftp.receiveBuffSize
Allow specifying a buffer size when receiving data from the data channel.

### ftp.retryAfterTimeoutOnCheck
If set, the FTP client will try to reconnect if the control connection has timed-out during the data transmission. This proves beneficial during prolonged transfers, preventing control channel blockages caused by specific firewalls.

### ftp.sendBuffSize
Allow specifying a buffer size when sending data on the data channel.

### ftp.setNoop
Allow specifying the "No-Operation" command. This command does not affect anything at all. It performs no action other than having the server send an OK reply. This command is used to keep connections with the FTP servers "alive" (connected) while nothing is being done.

### ftp.sharedKey
Configure an additional per-account shared key for a DissFTPd server supporting HMAC-SHA256 challenge-response. Unset by default; accounts without a server-side key use ordinary password authentication. Generate a separate 32-byte random key for each account with "openssl rand -hex 32" and provision its 64 hexadecimal characters securely in this option and the server's "sharedKeyFile.account" file. The server requires both the key proof and the account password; keep "ftp.nopassword=no". This is a secured option: do not put the key in scripts, logs or source control, and do not reuse an RCC or CLI shared secret. If configured, an unsupported server or rejected key fails login without password-only fallback. The key is not transmitted, but this authenticates rather than encrypts: plain FTP still exposes the password and file contents, so use a trusted secure tunnel with authenticated endpoints. Applies to the ftp module, not ftps.

### ftp.suffix
When using the "ftp.usetmp" option, this option allow setting the suffix to use for the temporary file name (e.g. ".tmp").

### ftp.useAppend
Force the use of the APPE FTP command (for appending) instead of the STOR FTP command when pushing a file. This is useful, for example, when one wants to push files to "/dev/null" in order to test network performance and bypass disk storage.

### ftp.useNoop
When the "ftp.keepAlive" option is configured, then this option allow sending NOOPS commands to the remote server in order to keep the connection alive. The value of this option specify the interval between 2 sending of the NOOPS command. A value of 0 deactivate the sending of the NOOPS command. A custom NOOPS command can be specified with the "ftp.setNoop" option.

### ftp.usecleanpath
When using the "ftp.mkdirs" command this option allow forcing the FTP client to fix directory pathnames (e.g. remove multiple instances of /).

### ftp.usenlist
Force using the NLIST command on the remote FTP server when doing a directory listing instead of the standard LIST. This options is required for some FTP servers which do not allow (or do not implement) the LIST command. If a LIST is required and only NLIST is available, the "ftp.ftpLike" option can be used.

### ftp.usesuffix
If set and the "ftp.mksuffix" is set as well then the suffix specified in the "ftp.suffix" option will be concatenated to the generated suffix (e.g. ".3te.tmp").

### ftp.usetmp
Force using a temporary name when transmitting a file to the remote FTP server. Once the transmission has completed successfully, the file is renamed with its final target name. The temporary file name is by default the file name with the ".tmp" suffix concatenated to it, however this behavior can be customized with the "ftp.mksuffix", "ftp.usesuffix", "ftp.prefix" and "ftp.suffix" options.

## Ftps Options

### ftps.closeTimeOut
Defines the time the connection should wait before closing, after receiving the close signal, ensuring that the connection closure process adheres to the specified timeout. If the close operation exceeds this timeout duration, the system may forcibly terminate the operation, allowing the program to proceed without waiting indefinitely for the connection to close.

### ftps.connectionTimeOut
Defines the duration the system should wait for the connection to be established. If the connection process takes longer than the specified timeout duration, it will result in a timeout exception or a failure to establish the connection within the specified time frame.

### ftps.connectionType
Set security options such as FTPS (FTP over SSL/TLS) or FTPES (explicit FTP over SSL/TLS), enabling secure connections for FTP operations. By invoking this method, the FTPS client can establish secure communication channels between the client and server.

### ftps.cwd
Allow changing directory just after the login (a "cd" command is issued with the specified directory).

### ftps.deleteOnRename
If set, the FTPS client tries to delete the target file before doing a rename (e.g. when using temporary file names with the "ftps.usetmp" option).

### ftps.ignoreCheck
If set, the remote size of the file is not checked after an upload has been completed. If not set, the remote size of the uploaded file is checked and compared against the size of the source file.

### ftps.ignoreDelete
If not set, the FTPS client tries to delete the target file before the upload is processed.

### ftps.ignoreMkdirsCmdErrors
If set, ignore any error occurring during the execution of the command specified in "ftps.preMkdirsCmd" or "ftps.postMkdirsCmd".

### ftps.keepAlive
Allow keeping FTPS control connections alive in a pool. If the connection is unused for longer than the duration specified by this option then the connection is closed and removed from the pool. A duration of zero is interpreted as no pooling.

### ftps.listenAddress
Allow specifying the listen address used by the FTPS client (e.g. when waiting for an incoming data connection). By default, the system will pick up a valid local address. A value of "0.0.0.0" will cause the binding of all the valid network interfaces.

### ftps.login
Allow setting the login while logging into the remote FTPS server. This is overwriting the login set through the interface.

### ftps.md5Ext
Configure the extension used for the checksum sidecar file when requesting a checksum with "ectrans.createChecksum". Only applied when "ectrans.checksumAlgorithm" is "MD5" (the default) and "ectrans.checksumExt" is not set; for other algorithms, use "ectrans.checksumExt" instead, or leave both unset to use the algorithm's default extension (e.g. ".sha256").

### ftps.mkdirs
Allow creating the directory named by the target pathname, including any necessary but non-existent parent directories.

### ftps.mkdirsCmdIndex
When using the "ftps.preMkdirsCmd" and "ftps.postMkdirsCmd" options, this index allow selecting the directories for which a command should be triggered. For example, if the directory is "/home/uid/test/data/out/bin", an index of 3 will make sure the FTP client start the "preMkdirsCmd" and/or "postMkdirsCmd" commands for the "home", "uid" and "test" directories. If the index is negative then the selection start from the end of the path instead of the beginning. In the previous example it would make sure the FTPS client start the "preMkdirsCmd" and/or "postMkdirsCmd" commands for the "data", "out" and "bin" directories. Please note that the full path is taken into account as defined in the directory field. To define a home directory that should not be taken into account in this process, it should be defined through the "ftps.cwd" option.

### ftps.mksuffix
If set, the FTPS client will generate a random suffix for the "ftps.usetmp" option with 3 characters (e.g. ".3te"). If this option is used then the "ftps.prefix" and "ftps.suffix" options are ignored. The "ftps.usesuffix" option can be used to customize the created suffix.

### ftps.passive
Allow selecting the Passive or Active FTPS mode. In Passive mode, the FTPS client initiates both connections to the server, solving the problem of firewalls filtering the incoming data port connection to the client from the server. In Active mode, the FTPS client connects from a random unprivileged port (N &gt; 1023) to the FTPS server command PORT, usually port 21. Then, the client starts listening to port N+1 and sends the FTP command PORT N+1 to the FTPS server. The server will then connect back to the client specified data port from its local data port, which is usually port 20.

### ftps.password
Allow setting the password while logging into the remote FTPS server. This is overwriting the password set through the interface.

### ftps.port
Allow specifying the port number of the remote FTPS server to connect to (used to open the control channel).

### ftps.postConnectCmd
Allow issuing an FTP command on the remote FTPS server right after the control connection is established (multiple commands can be specified using the semi columns separator).

### ftps.postGetCmd
Allow issuing an FTP command on the remote FTPS server right after getting a file (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file which was just retrieved.

### ftps.postMkdirsCmd
Allow issuing an FTP command on the remote FTPS server right after creating a directory (multiple commands can be specified using the semi columns separator). The parameter "$dirname" can be introduced in the commands and it gives the name of the directory just created (including all the parent directories). The parameter "$uid" can also be introduced, and it gives the login name. Example: ftps.postMkdirsCmd="SITE CHMOD 0755 $dirname".

### ftps.postPutCmd
Allow issuing an FTP command on the remote FTPS server right after putting a file (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file which was just uploaded. If the "ftps.usetmp" option is used then it will give the temporary name. Example: ftps.postPutCmd="SITE CHMOD 0644 $filename".

### ftps.preCloseCmd
Allow issuing an FTP command on the remote FTPS server right before closing the control connection (multiple commands can be specified using the semi columns separator).

### ftps.preGetCmd
Allow issuing an FTP command on the remote FTPS server right before getting a file (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file which is going to be downloaded.

### ftps.preMkdirsCmd
Allow issuing an FTP command on the remote FTPS server right before creating a directory (multiple commands can be specified using the semi columns separator). The parameter "$dirname" can be introduced in the commands and it gives the name of the directory to create (including all the parent directories). The parameter "$uid" can also be introduced, and it gives the login name.

### ftps.prePutCmd
Allow issuing an FTP command on the remote FTPS server right before putting a file (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file which is going to be uploaded.

### ftps.prefix
When using the "ftps.usetmp" option, this option allow setting the prefix to use for the temporary file name (e.g. ".").

### ftps.protocol
Allows the selection of the SSL/TLS (Secure Sockets Layer/Transport Layer Security) protocol to use.

### ftps.readTimeOut
Defines the maximum time the system will wait for a response or data to be read from the server once the connection is established. If no data is received within the specified timeout duration, it may result in a timeout exception or failure to read data within the defined time frame.

### ftps.receiveBuffSize
Set the size of the buffer used for receiving data from the FTPS server. Adjusting the receive buffer size can potentially affect the efficiency of data transfer operations, especially when dealing with large amounts of data.

### ftps.sendBuffSize
Set the size of the buffer used for sending data to the FTPS server. Adjusting the send buffer size can potentially impact the efficiency of data transfer operations, particularly when dealing with larger volumes of data.

### ftps.strict
If enabled, enforce SSL certificate validation.

### ftps.suffix
When using the "ftps.usetmp" option, this option allow setting the suffix to use for the temporary file name (e.g. ".tmp").

### ftps.useAppend
Force the use of the APPE FTP command (for appending) instead of the STOR FTP command when pushing a file. This is useful, for example, when one wants to push files to "/dev/null" in order to test network performance and bypass disk storage.

### ftps.useNoop
When the "ftps.keepAlive" option is configured, then this option allow sending NOOPS commands to the remote server in order to keep the connection alive. The value of this option specify the interval between 2 sending of the NOOPS command. A value of 0 deactivate the sending of the NOOPS command.

### ftps.usecleanpath
When using the "ftps.mkdirs" command this option allow forcing the FTPS client to fix directory pathnames (e.g. remove multiple instances of /).

### ftps.usesuffix
If set and the "ftps.mksuffix" is set as well then the suffix specified in the "ftps.suffix" option will be concatenated to the generated suffix (e.g. ".3te.tmp").

### ftps.usetmp
Force using a temporary name when transmitting a file to the remote FTPS server. Once the transmission has completed successfully, the file is renamed with its final target name. The temporary file name is by default the file name with the ".tmp" suffix concatenated to it, however this behavior can be customized with the "ftps.mksuffix", "ftps.usesuffix", "ftps.prefix" and "ftps.suffix" options.

## Gcs Options

These options help fine-tune the Google Cloud Storage transfer module (gcs) and are accessible via the host editor.

### gcs.allowEmptyBucketName
Allow empty bucket names (no "gcs.bucketName" option). In that case the prefix and path specified in the directory field are used.

### gcs.bucketLocation
Allows specifying a bucket's geographic location. This is taken into account only when creating a new bucket, as this is non-editable metadata (together with the bucket name).

### gcs.bucketName
This option allows for the provision of the GCS bucket name. If the bucket name is not explicitly defined, it is extracted from the path specified in the directory field.

### gcs.chunkSize
Allows setting the chunk size for file upload. This can be sometimes beneficial for large files as they can be split into smaller pieces, thus allowing for a smoother and more reliable upload. The default GCS chunk size is 5MB, minimum is 256KB and maximum is 50MB. If smaller values then 256KB are specified, these are always round up to at least 256 KB.

### gcs.clientEmail
Allows specifying the client email associated with a Google service account. This client email enables a service account to interact with GCS buckets securely, supporting automation and access control in Google Cloud. 

### gcs.clientId
Allows specifying the client id, a 21 digit numeric identifier associated with a Google service account. If the value is not specified, then it is using the entry from the "login" field.

### gcs.ftpgroup
Allow forcing a group name in the listing output. Default group name is the login name.

### gcs.ftpuser
Allow forcing a user name in the listing output. Default user name is the login name.

### gcs.mkBucket
Allow creating missing buckets when pushing data. This requires specific permissions.

### gcs.parallelUpload
Enables Google's "parallel composite upload": the object is split into parts uploaded concurrently as temporary objects, then server-side composed into the final object. Disabled by default; mainly beneficial for large files on high-bandwidth links. Composite objects only expose a CRC32C checksum (no MD5).

### gcs.parallelUploadNumThreads
Number of threads used to upload parts concurrently when "gcs.parallelUpload" is enabled. If not specified, the underlying library manages its own cached thread pool.

### gcs.parallelUploadPartCleanupExistingBucket
When "gcs.parallelUploadPartMaxAge" is set, controls whether the "*.part" cleanup lifecycle rule is also applied to a bucket that already exists (i.e. was not created by ECPDS). Disabled by default so ECPDS never silently mutates the lifecycle configuration of a bucket it does not own; when enabled, the rule is only added (or updated) if an equivalent one is not already present.

### gcs.parallelUploadPartMaxAge
When "gcs.parallelUpload" is enabled, temporary "*.part" objects are normally deleted automatically once the final object has been composed. If a transfer is interrupted (e.g. the process is killed or the connection drops) before that cleanup completes, some part objects can be left behind permanently since Google Cloud Storage does not expire them on its own. When set to a positive duration, ECPDS ensures the bucket has an Object Lifecycle rule that automatically deletes any object whose name ends with ".part" once it is older than this duration, as a safety net against such leaks. Not set by default (no lifecycle rule is added/managed).

### gcs.parallelUploadPartSize
Size of each part uploaded concurrently when "gcs.parallelUpload" is enabled. If not specified, the underlying library's default (16MB) is used.

### gcs.port
TCP port used to build the URL shown in the log and in the delivery trace. It does not change the address that is contacted: the Google client library always connects to the Google Cloud Storage service.

### gcs.prefix
Allow specifying a prefix, which refers to a part of an object name that comes before the object name itself and is used to organize and categorize objects within a bucket.

### gcs.privateKey
Allows specifying a private key that is part of a public-private key pair associated with a Google service account. It is stored in a JSON key file that can be downloaded when the key is created.

### gcs.privateKeyId
Allows specifying a unique identifier (40-character alphanumeric string) for the private key within a Google service account key file. If the value is not specified then it is using the entry from the "password" field.

### gcs.projectId
Allows specifying the unique identifier for the project in which your Google Cloud Storage (GCS) bucket is created.

### gcs.protocol
Allows the selection of the SSL/TLS (Secure Sockets Layer/Transport Layer Security) protocol to use.

### gcs.scheme
URL scheme used to build the URL shown in the log and in the delivery trace when "gcs.url" is not set. It does not change the address that is contacted.

### gcs.sslValidation
If enabled, enforce SSL certificate validation.

### gcs.url
URL shown in the log and in the delivery trace. By default, it is built from the "gcs.scheme" and "gcs.port" options and the hostname field (scheme://hostname:port). It does not change the address that is contacted: the Google client library always connects to the Google Cloud Storage service.

## Http Options

These options help fine-tune the http transfer module and are accessible via the host editor.

### http.allowCircularRedirects
If enabled, permits the HTTP client to automatically follow redirects even if they form a circular loop, where a request redirects to a URL that has previously been visited in the same redirect chain.

### http.allowCrossAuthorityAuthRedirect
If enabled (default), redirects to a different scheme/host/port are still followed even when the request carries an Authorization or Cookie header, restoring the behaviour of every httpclient5 version before 5.6. Disable to opt into the newer, more restrictive default, which refuses to follow such a redirect at all rather than risk forwarding credentials to a different authority.

### http.attribute
Specify the anchor element within the parsed HTML document to use for extracting filenames. For instance, using "href" selects all elements with an "href" attribute. By default, it retrieves the text content of each element, excluding HTML tags, while including the textual content of its descendant elements.

### http.authcache
Allow handling Basic authentication by creating a cache and associating it with the target host. This is only used when "http.credentials" is enabled.

### http.authheader
Allow creating a Basic Authentication header. This header is commonly used for HTTP Basic Authentication, where the user-name and password are Base64-encoded and sent in the HTTP request headers to authenticate the client.

### http.avisoCursor
Set by the Master, do not set it. The progress marker of the Aviso acquisition.

### http.avisoDestination
Remote ECPDS destination to replicate. The source must enable notification.aviso and transfer events. Required in Aviso mode.

### http.avisoInventoryAt
Set by the Master, do not set it. The time of the last complete inventory of the Aviso acquisition.

### http.avisoMaxEvents
Maximum replayed events accepted in one acquisition cycle. Remaining events are replayed in subsequent scheduled cycles. This does not truncate inventory; listMaxFiles and listMaxDirs are hard inventory limits whose violation fails discovery without advancing the checkpoint.

### http.avisoMode
Enable bounded one-way ECPDS acquisition using an initial recursive inventory and native Aviso replay. Requires HTTPS, http.ftpLike=yes, http.mqttMode=no, acquisition.useSymlink=yes, acquisition.action=queue, acquisition.noretrieval=no and acquisition.deleteoriginal=no. Certificate and hostname validation default to enabled in Aviso mode; http.sslValidation and http.strict can be configured independently. Disabling either is insecure. The receiving Master durably saves acquisition progress after queue registration so discovery can resume after a restart. The Host Directory is the remote destination's portal root ("/destination/" or "/" for an account whose default destination is that destination). Nested target paths are preserved. No deletions are propagated. See docs/notifications/aviso-acquisition.md.

### http.avisoReconcile
Maximum interval between complete inventory reconciliations, in addition to immediate inventory on first use or expired notification history. Inventory is not an archive; overwritten/deleted historical versions may be unavailable.

### http.avisoSourceId
Stable logical source installation identity used to deduplicate file versions across source Movers. Defaults to avisoUrl. Keep unchanged across failover; use a new identity after restoring/resetting the source database sequence.

### http.avisoUrl
Remote Aviso base URL, ending in "/", for example "https://source.example/ecpds/aviso/". Required in Aviso mode. Inventory and version-pinned downloads use the sibling "data" API on the same origin. Use a read-only Data Portal account restricted to the source destination.

### http.credentials
When enabled, this feature configures the credentials for HTTP client authentication, using the provided user-name and password credentials to authenticate requests.

### http.dodir
When enabled (default), a GET request is processed to retrieve the listing output from the specified URL. If disabled, the listing output is the specified URL itself.

### http.enableContentCompression
If content compression is enabled (default), it means that the HTTP client requests compressed content from the server, aiming to reduce data transfer size and improve performance. This allows the HTTP client to handle compressed content from the server, if available and supported.

### http.encodeURL
This option cleans up paths by removing unnecessary segments (e.g. /./) and ensures that the path is properly formatted for URL use.

### http.failOnEmptySymlink
When enabled and a symbolic link is detected (URL does not end with "/" and no "Content-Length" found in header) with no "filename" attribute found in the "Content-Disposition" header, force the listing task to fail.

### http.filenameAttribute
In the context of a file upload (PUT or POST), this option allow specifying the name of the parameter or the key under which the binary content will be sent in the multipart request.

### http.ftpLike
When enabled, during the processing of a listing, it attempts to collect the necessary information to create an output similar to what would be obtained from an FTP server listing.

### http.ftpgroup
When "http.ftpLike" option is selected allow forcing a group name in the listing output. Default group name is the login name. 

### http.ftpuser
When "http.ftpLike" option is selected allow forcing a user name in the listing output. Default user name is the login name.

### http.gribIndexMode
Acquire individual GRIB2 messages from the ECMWF JSON Lines .index URL in the Host Directory and its same-basename .grib2 file, on the configured HTTP origin. Requires http.ftpLike=yes, http.mqttMode=no and http.avisoMode=no. Range responses must be uncompressed HTTP 206 with exact Content-Range and Content-Length. See docs/transfer-modules/http.md.

### http.gribIndexSelect
JSON object of exact metadata string values or non-empty arrays of strings, for example {"param":["2t","10u"],"levtype":"sfc"}. All keys must match; values in an array are alternatives. The default {} selects all records.

### http.gribIndexUrl
Optional fixed absolute HTTP(S) .index URL, identical to the Host Directory, for sources that publish one fixed index URL. Leave empty for rolling Directory URLs. Keep unchanged while queued fixed-URL messages are pending.

### http.hasParameters
By default, URL strings are encoded using URL encoding rules based on the UTF-8 character set. This encoding replaces certain characters in the string with their hexadecimal representations, making the string safe for use in a URL. This option allows encoding to be disabled if needed and should be enabled if the URL contains placeholders with '$' characters.

### http.headers
Allow the specification of additional headers to be included in the header list, alongside standard headers such as "User-Agent", "Accept" and authentication headers (if "http.authheader" is set). These headers will be sent to the HTTP server with every request.

### http.honorRetryAfter
When a "429 Too Many Requests" or "503 Service Unavailable" response is received, wait and automatically retry (up to "http.rateLimitRetryCount" times) instead of immediately failing. If enabled (default) and the response carries a "Retry-After" header, that value is honored (capped by "http.maxRetryAfter"); otherwise an exponential backoff starting at "http.rateLimitBackoff" is used.

### http.isSymlink
Allow forcing the symbolic link detector to always return the provided value.

### http.listMaxDirs
Specify the maximum nesting depth of the sub-directories that are listed.

### http.listMaxFiles
Allow specifying a maximum number of files which can be listed.

### http.listMaxThreads
Specify the maximum concurrent connections allowed for listing sub-directories.

### http.listMaxWaiting
Set the upper limit for the capacity of the queue handling requests for listing sub-directories. Attempt to add elements beyond the specified capacity will block until a listing has completed.

### http.listRecursive
Allow listing sub-directories recursively.

### http.maxRedirects
The maximum number of HTTP redirects to follow automatically when a request receives a redirect response (for example, 301 or 302). Prevents infinite redirect loops and allows the client to reach the final destination URL safely.

### http.maxRetryAfter
Upper bound on how long to wait before retrying a "429"/"503" response, whether the delay comes from a server-supplied "Retry-After" header or from the internal exponential backoff. Protects against a misconfigured or malicious server requesting an excessive wait.

### http.maxSize
Allow setting the maximum size for an HTML document when processing a GET request to retrieve the listing output.

### http.minRequestInterval
Enforce a minimum delay between the start of any two consecutive requests issued against this host (including requests made concurrently by "http.listMaxThreads" listing threads), so as to cap the request rate against a slow or rate-limiting site and avoid triggering a ban. Disabled (no pacing) by default.

### http.mqttAddPayload
Allow requesting the creation of a file, alongside the data file, containing the content of the MQTT payload. By default, the ".payload" extension is used, but this can be configured via the "acquisition.payloadExtension" option.

### http.mqttAlternativeName
This option allows specifying the name of the data file associated with a received notification. Typically, the name is extracted from a field within the message payload (e.g., in WIS2, the 'properties.data_id' field of the JSON message). When configured through the property editor, the option must be set to a static name. When configured through the script editor, the 'mqttPayload' parameter can be used. ECPDS assigns this parameter the content of the notification message (e.g., the JSON object in the case of WIS2). This parameter enables dynamic determination of the name, such as by extracting a field from 'mqttPayload'. By default the name is extracted from the HREF. The 'mqttTopic' parameter is also available.

### http.mqttAwait
While waiting for incoming notifications from the MQTT broker, this parameter represents the maximum duration to await before initiating a disconnection. This parameter works in conjunction with the "http.mqttMaxFiles" parameter, terminating the process upon the first occurrence, whichever comes first.

### http.mqttBody
This option allows specifying the content of the product when available inline within the notification message. Typically, the body is extracted from a field within the message payload (e.g., in WIS2, the 'mqttPayload.properties.content.value' field of the JSON message). When configured through the property editor, the option must be set to a static base64 string. When configured through the script editor, the 'mqttPayload' parameter can be used. ECPDS assigns this parameter the content of the notification message (e.g., the JSON object in the case of WIS2). This parameter enables dynamic determination of the body, such as by extracting a field from 'mqttPayload'; and avoids the need to connect to the remote site solely to retrieve the content. The 'mqttTopic' parameter is also available.

### http.mqttCleanStart
Sets the "Clean Start" flag for the MQTT connection. True indicates a new session and requests the broker to clear any previous session state (the broker will not restore previously saved information, such as subscriptions or message queues). False indicates a continuation of an existing session, and the broker maintains any previous session state (e.g. subscriptions and message queues).

### http.mqttConnectionTimeout
Set the maximum time that the client will wait for the MQTT connection to be established.

### http.mqttHref
This option allows specifying the HREF to use for retrieving the data content associated with the received notification and should specify an HTTP or HTTPS URL. Typically, this is extracted from a field within the message payload (e.g., in WIS2, the 'links[0].href' field of the JSON message). When configured through the property editor, this option can only be a static URL. When configured through the script editor, the 'mqttPayload' parameter can be used. ECPDS assigns this parameter the content of the notification message (e.g., the JSON object in the case of WIS2). This parameter enables inspection of the metadata and the application of filtering to process only relevant notifications, and to build the HREF dynamically; such as by extracting a field from the 'mqttPayload' parameter. The 'mqttTopic' parameter is also available.

### http.mqttKeepAliveInterval
Set the interval at which the client should send a "keep alive" message to the MQTT broker. "Keep alive" messages are used to maintain the connection between the client and the broker. If there is no other communication between the client and the broker within the specified interval, the client sends a "keep alive" message to ensure the connection remains active.

### http.mqttMaxFiles
While waiting for incoming notifications from the MQTT broker, this parameter represents the maximum number of files to await before initiating a disconnection. This parameter works in conjunction with the "http.mqttAwait" parameter, terminating the process upon the first occurrence, whichever comes first.

### http.mqttMode
True indicates the server nature as an MQTT server and the necessity to subscribe to obtain the list of data file references.

### http.mqttPersistence
Request for a persistence mechanism to be used, such as in-memory storage or file-based storage, responsible for handling the persistence of MQTT-related data (e.g., storing messages and subscriptions). This enables the MQTT client to resume its operation from the point of disconnection or during subsequent reconnects. In a multi-data mover environment, it is essential to use this parameter in conjunction with the "ecpds.moverListForProcessing" option, ensuring that the persistence mechanism consistently uses the same data mover for all subsequent requests.

### http.mqttPersistenceDirectory
If "http.mqttPersistence" is configured, and the persistence mechanism is set to file-based storage, this option allows for the modification of the directory used for persistence. By default, it uses the temporary directory of the data mover.

### http.mqttPersistenceMode
If "http.mqttPersistence" is set, this option allows the selection of the persistence mechanism, either in-memory storage (memory) or file-based storage (file).

### http.mqttPort
Allow specifying the MQTT port number of the remote MQTT/S server to connect to.

### http.mqttProfile
Select how an acquisition Host interprets received MQTT notifications. "script" (default) uses JavaScript with mqttPayload and mqttTopic to produce "http.mqttHref", "http.mqttAlternativeName", "http.mqttSize" and optional "http.mqttBody". "wis2" uses the bundled WIS2 data profile instead of message-extraction scripts and requires "http.mqttMode=yes" and "http.ftpLike=yes". Configure broker connectivity separately and put the topic filter in the Host Directory, for example "origin/a/wis2/+/+/data/core/#". The WIS2 profile validates notification identity and publication time, prefers an update link over a canonical link, and carries attribution and advertised integrity into the Data File metadata. It supports Base64 inline content up to 16 KiB of decoded bytes, including empty files, and checks advertised length and integrity; scheduled downloads also verify supported advertised integrity before completing. Installed extensions may register additional profile names. Unknown or incompatible selections fail the listing rather than falling back to script interpretation. This option does not enable a broker or control destination MQTT/CloudEvent publishing.

### http.mqttQos
Set the Quality of Service (QoS) level for messages published by the MQTT client. For a value of "0", the message is delivered at most once without any confirmation, offering the lowest delivery guarantee. For a value of "1", the message is delivered at least once, which may result in duplicates but ensures message delivery. For a value of "2", the message is delivered exactly once through a handshake process, guaranteeing no duplicates but involving higher communication overhead.

### http.mqttScheme
Allow specifying the MQTT scheme of the remote MQTT/S server to connect to.

### http.mqttSessionExpiryInterval
Allow specifying the maximum time duration that the broker should maintain the client session state after the client disconnects unexpectedly or intentionally. If the client does not reconnect within this specified interval, the broker will clean up the client session state.

### http.mqttSize
This option allows specifying the size of the data content associated with a received notification. Typically, the size is extracted from a field within the message payload (e.g., in WIS2, the 'links[0].length' field of the JSON message). When configured through the property editor, the option must be set to a static size. When configured through the script editor, the 'mqttPayload' parameter can be used. ECPDS assigns this parameter the content of the notification message (e.g., the JSON object in the case of WIS2). This parameter enables dynamic determination of the data content size, such as by extracting a field from 'mqttPayload'; and avoids the need to connect to the remote site solely to retrieve the size. The 'mqttTopic' parameter is also available.

### http.mqttSubscriberId
Allow specifying the client identifier for the MQTT client being created. must be unique among all clients connected to the MQTT broker. It identifies the client to the broker during the connection process. It allows the MQTT broker to remember the client subscriptions and other session-related information, enabling features such as message persistence, retained messages, and resumption of subscriptions upon reconnection.

### http.mqttTime
This option allows specifying the creation time in UTC milliseconds from the epoch of the data file associated with a received notification. Typically, the time is extracted from a field within the message payload (e.g., in WIS2, the 'properties.datetime' field of the JSON message). When configured through the property editor, the option must be set to a static time. When configured through the script editor, the 'mqttPayload' parameter can be used. ECPDS assigns this parameter the content of the notification message (e.g., the JSON object in the case of WIS2). This parameter enables dynamic determination of the time, such as by extracting a field from 'mqttPayload'; and avoids the need to connect to the remote site solely to retrieve the time. The 'mqttTopic' parameter is also available.

### http.mqttUrl
Allow specifying an alternative URL to connect to the MQTT/S server. By default, the URL is constructed using the "http.mqttScheme", "http.mqttPort" options and hostname field (mqttScheme://hostname:mqttPort).

### http.multipartMode
In the context of a file upload (PUT or POST), defines how the multipart entity handles and encodes the parts within it. This value should be set according to the requirements of the HTTP server.

### http.parser
Allow specifying which parser should be used to interpret and extract file listings from content retrieved from the remote HTTP/S endpoint; supported values are html, csv, json, xml, stac, and script, allowing the system to parse different remote listing formats such as web directory listings, CSV feeds, JSON/XML APIs, STAC catalogs, and user-defined JavaScript-based parsing logic when built-in parsers are not sufficient.

### http.parserOptions
Allow passing key=value pairs (comma-separated) to configure the selected parser, overriding its built-in defaults. For json: arrayPath (dot-path to the array of items), nameField (field used as the entry name), urlField (field used as the download URL), timeField (field used as the modification time). For xml: same keys but arrayPath uses dot-notation (e.g. items.item). For csv: delimiter (column separator), nameCol (0-based column index for the name), urlCol (column index for the URL), timeCol (column index for the time). For stac: arrayPath (default features), nameField (default id), urlField (dot-path to the asset href, default assets.data.href), timeField (default properties.start_datetime). Example for json: arrayPath=results,nameField=filename,urlField=download,timeField=modified.

### http.port
Allow specifying the port number of the remote HTTP/S server to connect to.

### http.protocol
Allows the selection of the SSL/TLS (Secure Sockets Layer/Transport Layer Security) protocol to use.

### http.proxy
Allow specifying a HTTP proxy when connecting to the remote site (e.g. "host=proxy.domain.ms,protocol=https,port=8080").

### http.rateLimitBackoff
Base delay used for the exponential backoff applied between retries of a "429"/"503" response when no (or no "http.honorRetryAfter") "Retry-After" header is present. The delay doubles on each further retry (1x, 2x, 4x, ...) plus a random jitter of up to 20%, and is capped by "http.maxRetryAfter".

### http.rateLimitRetryCount
Maximum number of automatic retries performed for a single request that keeps receiving "429"/"503" responses, before giving up and surfacing the error as usual. This is independent from (and in addition to) the generic "ectrans.retryCount", which retries the whole transfer rather than a single request.

### http.scheme
Allow specifying the scheme when connecting to the remote site.

### http.select
Enable the specification of a CSS query when listing the HTML document. The default query selects all anchor (&lt;a&gt;) elements that contain an "href" attribute within the HTML document, essentially extracting all links from the document.

### http.sslValidation
If enabled, enforce SSL certificate validation.

### http.strict
Enforce TLS hostname verification. Defaults to enabled for Aviso acquisition when unset; other HTTP modes retain their normal default. Set to no only to explicitly accept a hostname mismatch; this is insecure. Independent of certificate-chain validation controlled by http.sslValidation.

### http.supportedProtocols
This parameter defines which protocols can be used during the SSL handshake process to establish a secure connection with the HTTPS server.

### http.tokenExpiry
Written by the module, do not set it. The expiry time of the current access token, in milliseconds since the epoch.

### http.tokenFunction
Specify the name of the JavaScript function defined in the script editor that will be called to obtain a bearer token when none is cached or the current token is about to expire. The function receives two script-global objects: "setup" (read-only view of the current host options, accessible via setup.get("http.optionName")) and "http" (a helper providing get(url, headers) and post(url, headers, body) methods for making HTTP/S requests). In addition to regular option keys, "setup" exposes three virtual keys: "http.login" (username from the host location), "http.password" (password from the host location), and "http.basicAuth" (pre-computed "Basic &lt;base64(login:password)&gt;" value ready to use as an Authorization header). The function must return a nested JavaScript object using the module name as the top-level key, e.g. { http: { tokenValue: "Bearer eyJ...", tokenExpiry: 1234567890000 } }, where "tokenValue" is the full token string and "tokenExpiry" is the optional expiry time as a Unix timestamp in milliseconds. If "tokenExpiry" is omitted or zero, the token is treated as single-use and will be refreshed on every transfer. Defaults to "getAuthToken".

### http.tokenHeader
Specify the HTTP request header name into which the cached bearer token value (obtained via the function named in "http.tokenFunction") will be injected for every outgoing request. Defaults to "Authorization", which is the standard header used for OAuth 2.0 bearer tokens (e.g. "Authorization: Bearer eyJ..."). Change this if the remote server expects the token in a non-standard header.

### http.tokenLookahead
Specify the number of seconds before the token expiry time (stored in "http.tokenExpiry") at which the token should be proactively refreshed. For example, a value of 60 means the token will be renewed one minute before it expires, avoiding failed requests caused by using a token that expires mid-transfer. Defaults to 60 seconds.

### http.tokenValue
Written by the module, do not set it. The current access token.

### http.uploadEndPoint
In the context of a file upload (PUT or POST), this option allow specifying the URL or route on the remote server that expects incoming data using the PUT or POST method for uploading purposes. This endpoint is designed to handle and process the incoming data according to the server logic or application requirements. By default the name of the target file is used.

### http.urlIsFile
When enabled, treats the URL used for listing as a direct reference to the file to be retrieved, rather than a directory to crawl. A single HEAD (or GET if "http.useHead" is false) request is issued to that URL to obtain the file size and last-modified date, and a single-line FTP-like listing entry is produced. Use this when the acquisition URL points directly to the file and no directory index page exists at that URL.

### http.urlIsFileName
When "http.urlIsFile" is enabled, this option allows forcing a specific filename for the resulting FTP listing entry. The URL becomes the symlink source and the specified name becomes its target (e.g. the entry is formatted as "URL -&gt; filename" with symlink permissions). Use this when the URL itself does not contain a meaningful filename (e.g. it contains query parameters or is an opaque path).

### http.urldir
When performing a listing, a "/" is appended to the end of the URL if it lacks parameters (i.e. no "?" is found in the URL) or does not end with an extension such as ".html", ".htm", or ".txt". This option allows overriding the default behavior and enforcing a specific choice.

### http.useHead
This option allows the use of the HEAD HTTP method whenever feasible (i.e. allowed by the remote site and compliant with the underlying HTTP request). If the HEAD HTTP method is not viable, a GET request will be used as an alternative, retrieving only the pertinent information from the headers. While this method provides the necessary information, it can be resource-intensive for the remote HTTP server. Enabling this option is advisable whenever possible.

### http.useMultipart
In the context of a file upload (PUT or POST) specify if a multipart entity should be used.

### http.usePost
In the context of a file upload, specify whether to use an HTTP POST method instead of an HTTP PUT method.

## Incoming Options

These options help fine-tune the data portal for the underlying destination and are accessible via the destination editor.

### incoming.dateformat
Allow specifying the date format when using the "$date" parameter in the "incoming.uniquename" and "incoming.metadata" options.

### incoming.delay
Allow specifying a delay when creating the scheduled time for a file pushed by a user via the data portal. By default the scheduled time is the current time.

### incoming.downloadPeriod
Define the rolling time window for the download byte quota set by "incoming.maxDownloadBytes". If not set, the quota is disabled.

### incoming.event
Enable the generation of an event when a user pushes a file through the data portal, triggering a notification system push (e.g. MQTT).

### incoming.failOnMetadataParsingError
Enable failure upon unsuccessful parsing of metadata provided through the "incoming.metadata" option. When enabled, parsing errors result in the file being discarded.

### incoming.lifetime
Allow specifying a lifetime for a file pushed by a user via the data portal. When a data transfer has exceeded its designated lifetime, it is marked as expired and becomes unavailable for dissemination or download.

### incoming.maxBytesPerSecForInput
Allow capping the transfer rate for downloads via the data portal.

### incoming.maxBytesPerSecForOutput
Allow capping the transfer rate for uploads via the data portal.

### incoming.maxDownloadBytes
Define the maximum number of bytes that can be downloaded (pulled) from this destination within the rolling time window defined by "incoming.downloadPeriod". If the limit is reached, new download connections from this destination will be refused. If not set, the quota is disabled.

### incoming.maxUploadBytes
Define the maximum number of bytes that can be uploaded (pushed) to this destination within the rolling time window defined by "incoming.uploadPeriod". If the limit is reached, new upload connections to this destination will be refused. If not set, the quota is disabled.

### incoming.metadata
Enable the specification of metadata for a file uploaded by a user through the data portal. Use placeholders like "$date", "$timestamp", "$destination", "$target", "$original", and "$timefile" within the metadata, which will be substituted by their respective values.

### incoming.order
If sorting is requested with "incoming.sort", indicate whether the listing should be in ascending (asc) or descending (desc) order.

### incoming.priority
Enable the setting of a priority for a file pushed by a user via the data portal.

### incoming.rootdir
Allow specifying an alternative name than the destination name when displaying the path to this destination through the data portal.

### incoming.sort
Allow specifying if the listing through the data portal should be sorted by size, target name, or time.

### incoming.standby
Enable the enforcement of standby mode for a file pushed by a user via the data portal.

### incoming.tmpDetect
When a user uploads a file through the data portal, enabling this feature forces the use of incoming.tmpPattern to determine whether the file is temporary. If flagged as temporary, the file remains in standby mode until the user renames it to its final name.

### incoming.tmpPattern
When incoming.tmpDetect is enabled, this feature allows specifying a regex pattern to identify temporary files. By default, a file is considered temporary if its filename (excluding the path) starts with a dot and/or ends with the .tmp or .temp extension (case-insensitive).

### incoming.uploadPeriod
Define the rolling time window for the upload byte quota set by "incoming.maxUploadBytes". If not set, the quota is disabled.

### incoming.version
Allow specifying an optional version number for a file pushed by a user via the data portal.  Use placeholders like "$date", "$timestamp", "$destination", "$target", "$original", and "$timefile" within the version, which will be substituted by their respective values.

## Master Options

This option help fine-tune the virtual FTP server for accessing the underlying host and is accessible via the host editor.

### master.homeDir
Define the home directory when accessing this host via the virtual FTP server on the master. This is particularly helpful when the host is dedicated to acquisition and contains multiple directories.

## Monitor Options

These options allow customising the behaviour of the monitoring portal for individual Web Users.

### monitor.apiEnabled
Allow this Web User to use access tokens, the AI CLI and the REST API. When set to "no", new tokens are refused and the tokens this Web User already has stop working; they are kept and work again when set back to "yes" (default: "yes").

### monitor.apiMaxActiveTokens
Maximum number of active access tokens of this Web User. 0 or unset uses "[OperationalApi] personalTokenMaxActive" on the Master; at most 100.

### monitor.apiMaxConcurrent
Calls of this Web User that can run at the same time on the whole system, whichever Monitor and token they use. Over the limit a call waits a few seconds, then fails with RATE_LIMITED. 0 or unset uses "[OperationalApi] userMaxConcurrent" on the Master; at most 256.

### monitor.apiMaxTokenDays
Longest lifetime, in days, of an access token of this Web User. 0 or unset uses "[OperationalApi] personalTokenMaxDays" on the Master; at most 365.

### monitor.shareFeedback
Control the visibility of the "Share Feedback" icon in the portal header for this Web User. When set to "no", the feedback button is hidden. The change takes effect on the user's next login (default: "yes").

## Mqtt Options

These destination options configure scripted MQTT publications and independent native CloudEvent delivery. Topic, payload and message options apply to "mqtt.publish"; "mqtt.cloudEvents" uses its own topic and fixed message settings.

### mqtt.clientId
Restrict ordinary "mqtt.publish" messages to a specific subscriber client ID on each Data Mover's HiveMQ broker. Unset by default, which uses normal topic-based delivery to matching subscribers. This selects the recipient, not a publisher connection ID, and the target client must be subscribed to the publication topic; an unsuccessful targeted delivery is reported as a publication failure. Use a known, stable client ID configured on the subscriber, in addition to its Data Portal credentials and topic permissions. Does not target native "mqtt.cloudEvents" publications, which always use normal topic-based delivery.

### mqtt.cloudEvents
Enable durable MQTT publication of captured native CloudEvents; disabled by default. Requires the transfer event trigger ("incoming.event" on the destination or "acquisition.event" on the acquisition Host), the Master notification history and event repositories, and at least one configured Data Mover. Uses the topic "open-ecpds/notifications/" followed by the URL-encoded destination name, for example "open-ecpds/notifications/mqtt_demo"; change the prefix through the Master's "[NotificationHistory] mqttTopicPrefix" setting. The structured JSON has "specversion=1.0", type "org.openecpds.file.available.v1" and transfer metadata; no JavaScript is needed. Independent of "mqtt.publish" and "notification.aviso". Destination "mqtt.topic", "mqtt.payload", "mqtt.inlineMaxBytes", "mqtt.qos", "mqtt.retain", "mqtt.expiryInterval", "mqtt.contentType" and "mqtt.clientId" do not customize this publication: it uses QoS 1, no retain, no message-expiry interval and content type "application/cloudevents+json". History and pending deliveries are stored together, then retried independently for every configured Mover until broker acceptance; duplicates are possible, so deduplicate by CloudEvent source and ID. Subscribe before uploading: non-retained messages are not replayed to new subscribers. Subscribers need "portal.mqttPermission" for this topic; file-path permissions do not filter MQTT payloads. "notification.captureMode=strict" makes capture atomic with the transfer update, not with subscriber receipt.

### mqtt.contentType
Set the MQTT content-type property for ordinary "mqtt.publish" messages. Defaults to "text/plain"; use "application/json" when the payload is JSON. This labels the payload for consumers but does not generate, convert or validate its contents; build JSON explicitly in "mqtt.payload" or JavaScript. Native "mqtt.cloudEvents" messages always use "application/cloudevents+json", independently of this option.

### mqtt.expiryInterval
Set the MQTT message-expiry interval for ordinary "mqtt.publish" messages, for example "PT48H" for 48 hours. This limits how long the broker may keep a message awaiting delivery, including a retained message; it does not enable retention or change the file's lifetime. When unset, the interval is the transfer's remaining lifetime at publication time. Messages for transfers already missing or expired are skipped. "mqtt.retain" separately controls delivery of the latest message to new subscribers. Does not affect native "mqtt.cloudEvents" publications, which do not set a message-expiry interval.

### mqtt.inlineMaxBytes
Maximum original file size in bytes eligible for inline content in scripted "mqtt.publish" messages. Set this option in Properties before JavaScript executes; 0 disables it (the default), and values above 16384 are capped at 16384 bytes (16 KiB). For example, "mqtt.inlineMaxBytes=16384" allows a script to include files up to 16 KiB. When the complete file can be read within the limit and matches its recorded size, JSON.parse(mqttEventJson).contentBase64 contains its Base64-encoded bytes; an empty file produces an empty string. JavaScript must explicitly include this value in mqtt.payload. Larger files, unknown sizes, size mismatches and read failures omit contentBase64 without failing the notification. Base64 adds roughly one third to the payload size and is encoding, not encryption: subscribers authorized for the topic can read embedded content without authenticating to the Data Portal. Does not add file content to native "mqtt.cloudEvents" or Aviso events.

### mqtt.payload
Set the body of ordinary "mqtt.publish" messages as a static string in Properties, or return mqtt.payload from JavaScript to build a dynamic notification with JSON.stringify. There is no default payload; a missing, empty or whitespace-only payload skips publication. Use JSON.parse(mqttEventJson) to access id, filename, destination, size, dataFileId, transferId, publishedAt and expiresAt safely, without inserting filenames into script source. IDs are strings, size is a byte count and timestamps are UTC ISO-8601. For example, return {mqtt:{payload:JSON.stringify(JSON.parse(mqttEventJson))}}; set "mqtt.contentType=application/json" separately. File content is not included automatically; "mqtt.inlineMaxBytes" makes optional contentBase64 available to the script. Does not customize the native CloudEvent generated by "mqtt.cloudEvents".

### mqtt.publish
Enable ordinary MQTT publications using the destination's Properties or JavaScript; disabled by default. Requires the transfer event trigger ("incoming.event" on the destination or "acquisition.event" on the acquisition Host) and a nonempty "mqtt.payload". Publications are processed when a transfer completes or becomes available for download in HOLD. For an upload-only destination, "scheduler.standby=yes" makes files available without outbound dissemination. Set "mqtt.topic" and return a payload from JavaScript to customize the message; "mqttEventJson" supplies file metadata safely. This option does not enable native CloudEvents or Aviso access. Enabling both "mqtt.publish" and "mqtt.cloudEvents" produces independent publications, potentially on different topics. Broker acceptance is not confirmation of subscriber delivery or processing.

### mqtt.qos
Select the MQTT Quality of Service for ordinary "mqtt.publish" messages: 0 (at most once), 1 (at least once, the default) or 2 (exactly once at the MQTT protocol level). These levels describe MQTT delivery exchanges, not successful processing by a subscriber application; consumers should handle retries and duplicates appropriately. Does not affect native "mqtt.cloudEvents" publications, which always use QoS 1.

### mqtt.retain
Set the retain flag for ordinary "mqtt.publish" messages; disabled by default. When enabled, the broker stores the latest retained message for each topic and sends it to new matching subscribers, subject to message expiry. It is not a history of all messages: another retained publication on the same topic replaces the previous one. With a topic ending in "/", each appended target has its own topic and retained message. When disabled, subscribe before publication to receive a live notification. Native "mqtt.cloudEvents" messages always use retain=false, independently of this option; use Aviso replay for retained notification history when "notification.aviso" is enabled.

### mqtt.topic
Set the topic for ordinary "mqtt.publish" messages in Properties or by returning mqtt.topic from JavaScript. By default, the topic is the destination name followed by "/" and the target name. A configured topic ending in "/" also appends the target: "openecpds/demo/" publishes a file named "sample.txt" on "openecpds/demo/sample.txt". Without a trailing "/", the configured topic is used as-is for all files. Consecutive slashes are collapsed; date-grouped destinations use their formatted date and filename as the appended target. Subscribers need "portal.mqttPermission" for the resulting topic. Does not change the separate topic used by "mqtt.cloudEvents".

## Notification Options

These options control native notification capture and Aviso access for a destination.

### notification.aviso
Enable native notification history capture and read-only Aviso watch/replay access for this destination. Disabled by default. New notifications require the transfer event trigger: set "incoming.event=yes" on the destination for portal uploads, or "acquisition.event=yes" on the acquisition Host. Events describe completed transfers or files available for download in HOLD; "scheduler.standby=yes" supports an upload-only destination without outbound dissemination. The Master notification history and event repositories must be enabled. Data Portal users access "/ecpds/aviso/api/v1/watch" and "/ecpds/aviso/api/v1/replay" on a directly connected Mover using their destination access, get permission and file-path restrictions. A watch without a cursor receives new events only; replay requires a starting event ID or date within retained history. Does not require MQTT publishing or grant MQTT topic access. "mqtt.cloudEvents" controls independent durable MQTT delivery; "notification.captureMode" controls persistence guarantees.

### notification.captureMode
Select how native transfer notifications are persisted: "async" (default) queues capture in memory without blocking the originating transfer update, so a process failure, full queue or database error before persistence can lose an event. "strict" commits the transfer update and native history, including any requested MQTT outbox deliveries, in one database transaction before acknowledging the update. Strict capture failures fail the originating operation rather than silently reverting to asynchronous capture; retrying the same captured revision does not create another history/outbox record. Requires a transfer event trigger, either "notification.aviso=yes" or "mqtt.cloudEvents=yes", and the Master EventRepository plus "[NotificationHistory] enabled=yes" and "revisionFencing=yes" with the required database schema. Keep fencing enabled on any replacement Master when strict destinations are enabled. Strict capture does not wait for MQTT broker acceptance or subscriber processing, and does not make scripted "mqtt.publish" messages part of this transaction.

## Portal Options

These options help fine-tune the data portal for the underlying data user and are accessible via the data user editor.

### portal.accessGuide
Allow specifying whether the Access Guide button should be displayed in the data portal for this user. When set to false, the Access Guide button and its associated connection instructions are hidden.

### portal.closeAfterLastChannel
Close this user's SFTP/SCP SSH session this long after its last channel (SFTP or SCP transfer) closed, if the client has not opened a new channel in the meantime. Use it for clients that close their SFTP channel but never disconnect the SSH session, which would otherwise keep a connection slot (see "portal.maxConnections") until the idle timeout. A session that has not opened any channel yet is not affected. Accepts a duration with a unit (e.g. "30s", "2m"; a bare number means hours); "0s" disables it. If not set, the "closeAfterLastChannel" value of the [SshPlugin] group of the Mover configuration is used (disabled by default).

### portal.color
Allow specifying the color to be used for the header and footer sections (e.g. "black" or "#000000").

### portal.corsAllowOrigin
Sets the value of the Access-Control-Allow-Origin response header for HTTP GET/HEAD requests served through the DNS-mapped data portal path for this Data User. Use * to allow any browser origin (suitable for fully public datasets such as open data portals). A specific origin such as https://app.example.com can also be provided. When set, the headers Access-Control-Allow-Methods (GET, HEAD, OPTIONS), Access-Control-Allow-Headers (Range, Content-Type, Authorization) and Access-Control-Expose-Headers (Content-Range, Content-Length, Accept-Ranges, ETag, Last-Modified) are also added automatically, and OPTIONS preflight requests are answered with 204 No Content. Leave empty (default) to disable CORS for this user, in which case the global corsAllowOrigin value from the HttpPlugin configuration is used as a fallback.

### portal.deletePathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "delete" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.destination
Allow setting a default destination to prevent displaying the DATA/DESNAME directory within the path. For this to work, the destination must be activated and associated with this data user.

### portal.dirPathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "dir" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.disabledProtocols
Allow disabling specific protocols for this user. Accepts a comma-separated list of protocol names to disable. Supported values are: "https" (Web Portal login), "s3" (S3-compatible), "ftp" (FTP and FTPS), "ftps" (FTPS only), "sftp" (SFTP/SCP), and "dav" (WebDAV). For example, "ftp,sftp" disables FTP, FTPS and SFTP access; "https" blocks web portal login entirely (useful for pure SFTP or S3 users). All protocols are enabled by default (empty value). The Access Guide cards are also hidden for disabled protocols.

### portal.domain
Allow setting a default domain to prevent displaying the DATA directory within the path. This option is ignored if "portal.destination" is defined as it takes over.

### portal.downloadPeriod
Define the rolling time window for the download byte quota set by "portal.maxDownloadBytes". Accepts a duration. If not set, the quota is disabled.

### portal.excludeProtocols
Reject the sessions of this user that use one of the listed protocols. Accepts a comma-separated list of protocol names that must match exactly, for example "ftp,sftp". Excluding "ftp" also rejects "ftps". The check is made by the Data Mover when the session is opened and is separate from "portal.disabledProtocols", which turns the protocols off at the login stage. Empty by default: no protocol is excluded.

### portal.footer
Allow specifying the title to be displayed at the bottom of the page (e.g. "Copyright ECMWF").

### portal.geoblocking
This option accepts a list (separated by a comma) of continents, country ISO codes, and/or city names to restrict access to the data portal exclusively from those specified locations (e.g. "Europe" or "FR,Paris"). If there is no available source IP from the incoming connection or if the IP source does not map to any location (e.g. localhost or unknown), access will be denied.

### portal.getPathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "get" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.headerRegistry
Files served through the data portal can have specific headers based on their file extension. For example, MIME types defined through the Content-Type header are standard, but in some situations, one might want to define a custom MIME type for a specific extension. This option allows overwriting a default MIME type or creating a new one for a file extension. Accepts a value spanning multiple lines, with each line following this format: ({operator} {value}) {header-name1=value1;header-name2=value2 ...}. The {operator} can be '==', '!=', '.=', or '=.'. For example, a line might be: (== {*.grib}) Content-Type=application/grib. Please note the headers Accept-Ranges, Content-Disposition, ETag and Last-Modified cannot be modified.

### portal.idleTimeout
Close this user's SFTP/SCP SSH session after this long without any traffic (minimum 10 seconds). Client keepalives count as traffic. Lowering it frees the connection slots (see "portal.maxConnections") of clients that leave their SSH sessions open. Accepts a duration with a unit (e.g. "90s", "5m"; a bare number means hours). If not set, the "idleTimeout" value of the [SshPlugin] group of the Mover configuration is used (10 minutes by default).

### portal.inspectionMaxDuration
Maximum inspection duration. Empty means no time limit.

### portal.inspectionMaxMessages
Maximum scanner records inspected per request (physical messages for GRIB and BUFR). Zero means no record limit.

### portal.inspectorButton
Enable the file Inspector for this Data User (yes by default). Set to no to hide Inspector buttons and deny direct inspection requests.

### portal.inspectorGuide
Show the Inspector Guide button for this user (yes by default). Set to no to hide it; this setting is independent of portal.inspectorButton.

### portal.loginButton
Allow specifying whether the Login button should be displayed in the data portal for this user. When set to false, the Login button and its associated authentication interface are hidden.

### portal.maxConnections
Define the maximum concurrent connections allowed for this user.

### portal.maxConnectionsSchedule
Define time-based maximum concurrent connections for this user as a comma-separated list of entries in the format HH:MM-HH:MM=N (e.g. "00:00-08:00=200,08:00-20:00=50,20:00-24:00=100"). Times are in UTC. When the current time falls within a range, that maximum overrides the maxConnections value. If no range matches, maxConnections is used as the fallback.

### portal.maxDownloadBytes
Define the maximum number of bytes a user can download (pull from the portal) within the rolling time window defined by "portal.downloadPeriod". If the limit is reached, new connections will be refused. If not set, the quota is disabled.

### portal.maxRangesAllowed
This option allow setting the maximum count of ranges that can be provided in HTTP multipart/byteranges requests.

### portal.maxUploadBytes
Define the maximum number of bytes a user can upload (push to the portal) within the rolling time window defined by "portal.uploadPeriod". If the limit is reached, new connections will be refused. If not set, the quota is disabled.

### portal.mkdirPathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "mkdir" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.mqttPermission
This parameter defines the list of MQTT topics the data user is allowed to subscribe to (separated by a comma). In the pattern, the "+" symbol matches a single MQTT topic level and can occur at any position. For instance, "foo/+/bar" will match "foo/one/bar" or "foo/two/bar". The "#" symbol matches multiple entire MQTT topic levels but is solely applicable at the end of the topic pattern. For example, "foo/#" will match "foo/bar", "foo/bar/one", and "foo/bar/one/two".

### portal.msgDown
Allow specifying a text message to be displayed right after the listing.

### portal.msgTop
Allow specifying a text message to be displayed right before the listing.

### portal.mtimePathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "mtime" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.order
If sorting is requested with "portal.sort", indicate whether the listing should be in ascending (asc) or descending (desc) order.

### portal.putPathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "put" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.recordHistory
If enabled, specify that any upload or download must be added to the data transfer history list. Disabling this option can be useful if this is an anonymous user triggering too many requests.

### portal.recordSplunk
If enabled, emit an INH (INcoming History) event for each upload or download to the configured operational event outputs (Splunk file and/or OpenTelemetry).

### portal.registrationAdminEmail
Specify the administrator email address to notify when a new self-service registration is submitted or when a subscriber verifies their email and is awaiting approval. Only used when the Portal Service is set to "Self-Service". If left empty, no admin notification is sent.

### portal.registrationAutoApprove
When set to true, self-service subscriber accounts are activated automatically as soon as the subscriber verifies their email address, and their login credentials are sent immediately by email. When set to false (the default), a new registration is put in "Awaiting Approval" state and must be manually activated by an administrator via the Portal Subscribers page. Only used when the Portal Service is set to "Self-Service".

### portal.registrationEmailExtraAccess
Optional extra text (plain or HTML) to append to the "Your data portal access is ready" email sent to subscribers when their account is activated. Use this to include organisation-specific onboarding instructions, usage guidelines, or support contact details. Only used when the Portal Service is set to "Self-Service".

### portal.registrationEmailExtraVerify
Optional extra text (plain or HTML) to append to the "Verify your data portal registration" email sent to new subscribers during self-service registration. Use this to include organisation-specific instructions, terms of use, or contact information. Only used when the Portal Service is set to "Self-Service".

### portal.renamePathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "rename" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.rmdirPathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "rmdir" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.simpleList
Indicate whether the listing should be displayed as an HTML page or a simple text list of files. Enabling this option can be advantageous when accessing through a command-line interface.

### portal.sizePathPermRegex
Allow the configuration of a regular expression (regex) to control whether the "size" operation is permitted. The regex is applied to the full path, including the domain name. A valid value could be: "(.*):/data/incoming/(.*)".

### portal.sort
Allow specifying if the listing should be sorted by size, target name, or time.

### portal.tab
Allow specifying the text to be displayed on the browser tab (&lt;title&gt; HTML tag).

### portal.title
Allow specifying the title to be displayed at the top of the page (e.g. "Personal Data Store (PDS)").

### portal.trafficStats
Allow specifying whether the traffic statistics section (connection count and quota usage) should be displayed in the data portal for this user. When set to false, the traffic stats panel is hidden regardless of any connection limit configured via "portal.maxConnections".

### portal.triggerEvent
If deactivated, block any transfer history or Splunk recording from being initiated.

### portal.triggerLastRangeOnly
If enabled, generate one aggregate event when an HTTP multipart/byteranges download ends, including bytes written before an interruption. Otherwise, generate an event for each individual range.

### portal.updateLastLoginInformation
Specify whether the last login information should be recorded for this user. For anonymous access, it might be desirable to deactivate recording to prevent flooding the underlying database.

### portal.uploadPeriod
Define the rolling time window for the upload byte quota set by "portal.maxUploadBytes". Accepts a duration. If not set, the quota is disabled.

### portal.warning
Allow specifying a warning message to be displayed after the header (e.g. "Service downtime scheduled, apologies for the inconvenience!").

### portal.welcome
When accessing the data portal with the FTP protocol, this option enables the configuration of a welcome banner for the user.

## Proxy Options

These options help fine-tune the replication process for the underlying proxy host and are accessible via the host editor.

### proxy.httpMoverUrl
Allow specifying an alternative HTTP URL for the data mover. This URL is used by the continental data mover to relay information regarding its activity. By default, the data mover responsible for sending the request to the continental data mover is used. This feature can be beneficial if only a single data mover is accessible to the continental data mover.

### proxy.httpProxyUrl
Allow specifying a HTTP proxy when connecting to the continental data mover.

### proxy.modulo
Specify the number of unsuccessful data transmission on the continental data mover before trying from the local data mover (once in every "proxy.modulo" attempts).

### proxy.root
The continental data mover reached through this Proxy Host identifies itself to the MasterServer using its own [Login] "root" setting, which does not have to match this Host's name. Set this option to that exact root value so the MasterServer can tell which continental data mover this Proxy Host actually points to - used to know whether it is currently alive and, together with this Host's own address, to place it correctly on the "Live ECPDS Earth" globe. If left empty and this is the only enabled Proxy Host, its address is used anyway, since there is no other candidate; with more than one enabled Proxy Host, this must be set on each one, or none of the unconfigured ones will get a marker.

### proxy.timeout
Specify the connect timeout duration for connecting to the continental data mover HTTP URL.

### proxy.useDestinationFilter
When enabled, this option ensures that the compression method used for data replication to Proxy Movers, as well as the ectrans.filterpattern and ectrans.filterMinimumSize settings, match those defined for the Destination.

## Retrieval Options

These options help fine-tune the data retrieval process for the underlying acquisition host and are accessible via the acquisition host editor.

### retrieval.chunkConnections
Maximum number of chunks retrieved in parallel for one file (see "retrieval.chunkSize"). For an acquisition host the extra connections are counted against the maximum number of connections allowed for the host and only the ones available are used. For a source host there is no limit other than this value.

### retrieval.chunkMinimumFileSize
Minimum size of the files retrieved by chunks (see "retrieval.chunkSize"). When not set, the files bigger than two chunks are retrieved by chunks.

### retrieval.chunkPattern
Regex matched against the full source filename. Only the matching files can be retrieved by chunks (see "retrieval.chunkSize"). By default all the files are allowed.

### retrieval.chunkSize
Size of the chunks used to retrieve the large files in several pieces (e.g. 512M). When set, a file of at least "retrieval.chunkMinimumFileSize" matching "retrieval.chunkPattern" is retrieved by chunks of this size, up to "retrieval.chunkConnections" chunks being retrieved in parallel, and a failing chunk is retried from where it stopped instead of restarting the whole file. Only used by the data retrieval scheduler (never when a source is used to disseminate a file or by the Data Portal), only when the transfer module supports it (sftp, http and ecauth) and never for index files, files of unknown size, files deleted on the source after the retrieval or files using an input filter. Disabled by default.

### retrieval.interruptSlow
Terminate slow data retrievals upon reaching the specified maximum duration in "retrieval.maximumDuration" or the minimum rate defined in "retrieval.minimumRate".

### retrieval.maximumDuration
Maximum duration allowed for a data retrieval.

### retrieval.minimumDuration
Minimum duration before starting to check the transfer rate and maximum duration allowed.

### retrieval.minimumRate
Minimum rate allowed for a data retrieval.

### retrieval.rateThrottling
Maximum rate allowed for a data retrieval.

## S3 Options

These options help fine-tune the Amazon S3 transfer module (s3) and are accessible via the host editor.

### s3.acceleration
Enable the transfer acceleration mode for uploading and downloading objects in the S3 buckets. When transfer acceleration is enabled for an S3 bucket, Amazon S3 uses the CloudFront global content delivery network (CDN) to accelerate the transfer of data between the client and the S3 bucket by optimizing the network path between them. Transfer acceleration might incur additional costs compared to standard S3 transfers, but it can significantly improve data transfer speeds in some scenarios, especially for long distance communication. Therefore, it is recommended to evaluate the use of transfer acceleration based on your specific requirements and use cases.

### s3.allowEmptyBucketName
Allow empty bucket names (no "s3.bucketName" option). In that case the prefix and path specified in the directory field are used.

### s3.bucketName
This option allows for the provision of the S3 bucket name. If the bucket name is not explicitly defined, it is extracted from the path specified in the directory field.

### s3.crossRegionAccess
When enabled, the S3 client automatically follows cross-region redirects (HTTP 301 PermanentRedirect) to reach the correct AWS region for the target bucket, without needing to set s3.region explicitly. Useful when the bucket region is unknown or when a single host is used for buckets spread across multiple regions.

### s3.disableChunkedEncoding
Allow disabling chunked encoding for PutObject and UploadPart requests. Setting this option has performance implications since the checksum for the payload will have to be pre-calculated before sending the data. If the payload is large this will affect the overall time required to upload an object. Using this option is recommended only if the endpoint does not implement chunked uploading.

### s3.disableSdkRetries
When enabled, disables the AWS SDK built-in retry logic for the S3 client. The SDK normally retries on certain transient errors (5xx responses, throttling) by replaying the request body, but this requires the input stream to support mark/reset. Since ECPDS feeds a non-resettable pipeline stream, a retry by the SDK results in "Content input stream does not support mark/reset, and was already read once". Enabling this option prevents that error for S3-compatible endpoints (such as MinIO, or Ceph) that may return responses the SDK considers retryable. ECpds handles its own retry logic at a higher level, so disabling SDK retries is safe. Default: no (SDK default retry policy applies).

### s3.dualstack
Enabling this option allows the client to utilize AWS-provided dual-stack endpoints when communicating with the Amazon S3 service. However, it assumes that the network environment of the data movers supports IPv6 and is appropriately configured to use it. This setting ensures attempts to utilize IPv6-capable endpoints for interactions with S3.

### s3.durationSeconds
Specifies the duration, in seconds, for which the temporary security credentials obtained from STS will remain valid. The value can range from a few minutes up to the maximum allowed by the IAM role configuration (typically 1 hour by default, but some roles may allow longer sessions). Once this time expires, the credentials can no longer be used to access AWS resources, and a new STS request is required.

### s3.enablePathStyleAccess
Enabling path-style access means that requests to Amazon S3 will use the path-style URL format, explicitly adding the bucket name in the request path, irrespective of whether the bucket name adheres to DNS naming conventions. This feature can be beneficial in scenarios where there are challenges with DNS-compliant bucket names or when accessing buckets not configured for virtual-hosted-style access. It is essential to note that although path-style access can be enabled, AWS strongly recommends using virtual-hosted-style access for S3 buckets whenever possible due to its superior performance and scalability.

### s3.externalId
An optional identifier used when assuming a role in another AWS account to prevent the 'confused deputy' problem. It allows the role owner to ensure that only trusted clients providing the correct externalId can assume the role.

### s3.ftpgroup
Allow forcing a group name in the listing output. Default group name is the login name.

### s3.ftpuser
Allow forcing a user name in the listing output. Default user name is the login name.

### s3.listenAddress
Allow specifying the source address used by the S3 client when connecting to the endpoint. By default, the system will pick up a valid local address.

### s3.mkBucket
Allow creating missing buckets when pushing data. This requires specific permissions.

### s3.multipartSize
When the file size is predetermined and exceeds this specified value, a multipart upload is initiated. If the file size is not known in advance (e.g. due to on-the-fly compression), a multipart upload is always performed.

### s3.numUploadThreads
Number of threads used to upload parts in parallel during multipart uploads. Increasing this value allows uploading a completed part to S3 while the next part is being filled from the source, improving throughput for large files. The default is 2.

### s3.partSize
This option allows for configuring the size of parts, measured in megabytes, used during multipart uploads.

### s3.port
Allow specifying the port number of the remote S3 endpoint to connect to.

### s3.prefix
Allow specifying a prefix, which refers to a part of an object key name that comes before the object name itself and is used to organize and categorize objects within a bucket.

### s3.protocol
Allows the selection of the SSL/TLS (Secure Sockets Layer/Transport Layer Security) protocol to use.

### s3.queueCapacity
Maximum number of part buffers that may be queued waiting for an upload thread. Together with numUploadThreads, this bounds peak heap usage during multipart uploads to approximately (numUploadThreads + queueCapacity) x partSize MB. When all slots are occupied the write thread blocks, providing back-pressure.

### s3.recursiveLevel
Specify the depth level while listing sub-directories. Keys are always listed flat; a value above 0 only lists again the keys that end with "/". A negative value behaves like 0.

### s3.region
Sets the region where the AWS service client will operate. Setting the region is crucial because it determines the geographical location of the S3 bucket and the AWS servers that will handle the requests. Set to "auto" to let OpenECPDS automatically discover the correct region for the bucket at connection time (via GetBucketLocation), which avoids 301 PermanentRedirect errors caused by misconfigured regions.

### s3.requestChecksumCalculation
Controls when the AWS SDK calculates checksums for outgoing requests. Accepted values are "WHEN_SUPPORTED" (calculate and send a checksum for all requests that support it) and "WHEN_REQUIRED" (only calculate checksums when the operation explicitly requires it). When this option is not set, the SDK default applies ("WHEN_SUPPORTED" for SDK v2.46+).

### s3.responseChecksumValidation
Controls when the AWS SDK validates checksums on incoming responses. Accepted values are "WHEN_SUPPORTED" (validate response checksums whenever the server provides one) and "WHEN_REQUIRED" (only validate when the operation explicitly requires it). When this option is not set, the SDK default applies ("WHEN_SUPPORTED" for SDK v2.46+).

### s3.roleArn
This option allows the provision of the Amazon Resource Name (ARN) of the IAM role to be assumed. It is part of the AWS Security Token Service (STS) and is used to request temporary security credentials by assuming an IAM role.

### s3.roleSessionName
This option enables the provision of the assumed role session, serving as a unique identifier or a descriptive name for the session. It is a component of the AWS Security Token Service (STS) and is used for requesting temporary security credentials by assuming an IAM role.

### s3.scheme
Allow specifying the scheme when connecting to the endpoint.

### s3.singlepartSize
When used alongside the "s3.useByteArrayInputStream" option, this allows for configuring the maximum size allowed for buffering during data transmission.

### s3.sslValidation
If enabled, enforce SSL certificate validation.

### s3.strict
If enabled, enforce hostname verification for SSL connections.

### s3.stsRegion
Sets the AWS region used for the STS AssumeRole call when a roleArn is configured, independently from s3.region (which only applies to the S3 client). Leave empty (recommended) to use the true global STS endpoint, which is exempt from AWS Organizations Service Control Policies that restrict allowed regions (aws:RequestedRegion) â a regional STS endpoint (e.g. the bucket's own region) can be denied by such policies even when the equivalent AWS CLI call succeeds via the global endpoint. Only set this to force a specific regional STS endpoint.

### s3.url
Allow specifying an alternative URL to connect to the endpoint. By default, the URL is constructed using the "s3.scheme", "s3.port" options and hostname field (scheme://hostname:port).

### s3.useByteArrayInputStream
When the file size is not known in advance (e.g. due to on-the-fly compression), a PutObject request is initiated. In this scenario, this option allows specifying whether a buffer should be used during data transmission. The buffer is used only if the file size does not exceed the value specified in the "s3.singlepartSize" option.

## Scheduler Options

These options help fine-tune the transfer scheduler for the underlying destination and are accessible via the destination editor.

### scheduler.activeTimeRange
Allow the specification of a list of time ranges, separated by commas, during which the scheduler for this destination is active. This feature enables the processing of dissemination only within the selected time ranges.

### scheduler.asap
Enabling this option schedules a data transfer submitted to this destination to start immediately (as soon as possible) by setting the schedule time to the current time. It is important to note that this action will override any option specified in the ecpds command (-asap option). Please be aware that the transfer may not start immediately if there are other pending files in the queue. Additionally, priorities will also influence the scheduling.

### scheduler.dateformat
Allow specifying the date format when using the "$date" parameter in the "scheduler.version" option.

### scheduler.delay
Allow adding a delay to the scheduled time of a data transfer submitted to this destination. This delay will be in addition to any existing delay already set up through the ecpds (-delay) command or the "incoming.delay" option for this destination.

### scheduler.force
When a file is pushed to this destination, this option allows modification of various scheduler parameters such as "scheduler.lifetime", "scheduler.delay", "scheduler.noRetrieval", "scheduler.asap", "scheduler.transfergroup", "scheduler.version" and "scheduler.standby". The "pattern" and "ignore" parameters use regular expressions (regex) to select specific files in a single line. For instance: scheduler.force = "asap=yes;standby=never;pattern=E1(.*)". This setting takes precedence over other parameters defined outside the "scheduler.force" option. If necessary, this option can be divided across multiple lines to provide specific rules for different groups of data transfers. In this case, each line should follow this format: " ({operator} filename) {options}". The {operator} can be one of the following: ".=" (starts with), "==" (equals to; if the filename part is between {} then it is considered a regex), "=." (ends with), "!=" (not equal to). For example: "(== {avhrr_n.*}) standby=never;delay=2h".

### scheduler.forceStop
If the "failOnDestinationNotFound" option is enabled in the "ECpdsPlugin" of the master (ecmwf.properties files), this setting allows any data transfer request submitted to this destination to be forcibly set to the STOP status.

### scheduler.gribIndex
Publish immutable GRIB source and index snapshots for authorized HTTP clients. Disabled by default. Enable explicitly on the destination; scripts, placeholders and global defaults cannot activate it. Enabling reserves all target names ending in .index, including dated and case-insensitive variants, and fails if any existing transfer (even deleted) uses that namespace or registration is in progress. Only successfully acquired .grib and .grib2 files with a verified acquisition SHA256 are eligible; an index appears only after successful snapshot publication. Existing transfers are never adopted as generated indexes. Disabling stops new snapshots without discarding ownership reservations; re-enabling checks collisions again.

### scheduler.lifetime
This option allows for changing the lifetime of any data transfer request submitted to this destination. When a data transfer has exceeded its designated lifetime, it is marked as expired and becomes unavailable for dissemination or download.

### scheduler.masterToNotifyOnDone
Allow notifying another master that a data transfer request has completed successfully and that the same transfer request on this other master should be stopped. This option requires the DNS name of the other master. The match for the transfer request on the other master is executed by conducting a search based on the destination name, target name, and transfer unique key. If the data transfer is located, it is then stopped; otherwise, no action is taken. For this to function, the other master must be accessible through its RMI port.

### scheduler.noRetrieval
This option allows for changing the "noRetrieval" flag of any data transfer request submitted to this destination.

### scheduler.requeueignore
When used alongside the "scheduler.requeueon" option, this feature allows the provision of a regex pattern to select the target names that do not need to be checked for duplicates.

### scheduler.requeueon
When a new data transfer request is processed in the queue, this option allows for enabling a check to find any other data transfer in the destination with the same target name but a different data transfer identifier. This situation may arise when multiple acquisition hosts are receiving data transfers from different sources but with identical file names. The check involves a JavaScript expression that can take the following parameters: "$time1" (the generation date of the initial file), "$time2" (the generation date of the found duplicate file), "$size1", "$size2", "$destination", and "$target" (e.g., "$size2 &gt; $size1"). If a duplicate is found according to the provided rule, then the current data transfer request is set on hold.

### scheduler.requeuepattern
When used alongside the "scheduler.requeueon" option, this feature allows the provision of a regex pattern to select the target names that need to be checked for duplicates.

### scheduler.resetQueueOnChange
When a new data file is retrieved via the retrieval scheduler, this option allows for requesting a reset of the queue for each destination containing a data transfer request associated with this file. For instance, if these new transfer requests have higher priority than the current ones in the queues, resetting the queues ensures that the latest order is immediately prioritized, bypassing the need to wait for ongoing data transfers in memory to complete.

### scheduler.standby
This option allows for changing the "standby" flag of any data transfer request submitted to this destination.

### scheduler.storagePolicy
Allow specifying the name of the Storage Lifecycle Policy to apply to this destination. It takes precedence over the policy order.

### scheduler.transfergroup
This option allows for changing the "transfergroup" of any data transfer request submitted to this destination.

### scheduler.version
Allow specifying an optional version number for any data transfer request submitted to this destination.  Use placeholders like "$date", "$timestamp", "$destination", "$target", "$original", and "$timefile" within the version, which will be substituted by their respective values.

## Sftp Options

These options help fine-tune the sftp transfer module and are accessible via the host editor.

### sftp.allocate
This parameter allows forcing ECPDS to request the target hostname from a web service. When activated, the provided hostname via the interface is disregarded. This feature proves beneficial when the remote site aims to implement a load-balanced mechanism based on factors such as the filename or file size to select the target host for a data transfer. This option requires two parameters: "url" and "req". "url" specifies the HTTP/S service to which the request is sent (using $filename and $filesize), while "req" details how to extract the hostname from the JSON-formatted response of the web service (e.g. "url=http://host/service?file=$filename&length=$filesize;req=json.host[0]").

### sftp.bulkRequestNumber
Specify how many requests may be sent at any one time. Increasing this value may slightly improve file transfer speed but will increase memory usage.

### sftp.chmod
If set, the file mode will be changed according to the value of this option once it has uploaded a file successfully (e.g. "640").

### sftp.cipher
Allow specifying the cipher algorithms to allow (e.g. "aes128-cbc,3des-cbc,blowfish-cbc"). The list of valid algorithms can be found at http://www.jcraft.com/jsch/README (multiple algorithms can be specified using the columns separator). By default all supported algorithms are allowed.

### sftp.clientVersion
Allow setting the client version string that will be presented to the SSH server when initiating a connection. The SSH protocol defines that the client sends its version string to the server as part of the initial handshake.

### sftp.commit
When the "sftp.allocate" option is enabled, this parameter becomes mandatory. It is used to signal the successful file transmission to the target host that was selected through the "sftp.allocate" process. The option requires two parameters: "url" and "req". "url" specifies the HTTP/S service where the notification is directed, while "req" specifies the expected HTTP status code returned from the service. The service hosted at the provided URL is expected to receive a POST request with the original JSON-formatted response obtained during the "sftp.allocate" process. If the received HTTP status code does not match the expected code, the data transmission is marked as failed within ECPDS. Depending on the configuration, this may result in the transfer request being re-queued.

### sftp.compression
Allow specifying the compression algorithms to allow (e.g. "zlib,none"). The list of valid algorithms can be found at http://www.jcraft.com/jsch/README (multiple algorithms can be specified using the columns separator). By default all supported algorithms are allowed.

### sftp.connectTimeOut
This value is used as the connection timeout. The value must be &gt; 0. A timeout of zero is interpreted as an infinite timeout. The default value is the same as the "sessionTimeOut" value.

### sftp.cwd
Allow changing directory just after the login (a "cd" command is issued with the specified directory).

### sftp.execCmd
Allow specifying a command (or list of commands) to execute on the SSH server once a file has been transmitted (multiple commands can be specified using the semi columns separator). The parameter "$filename" can be introduced in the commands and it gives the name of the file transmitted (source or target depending if the transmission was a upload or a download).

### sftp.execCode
Allow specifying the expected exit code of the command (or list of commands) started with the "sftp.execCmd" option. If the exit code is different from the one specified in this parameter then the transmission is tagged as failed.

### sftp.fingerPrint
Allow specifying a key fingerprint. It is a lower-case hexadecimal representation of the MD5 of a key (e.g. "22:fb:ee:fe:18:cd:aa:9a:9c:78:89:9f:b4:78:75:b4"). If a key fingerprint is defined then it is compared against the key fingerprint of the remote SFTP server when connecting. If it does not match then the connection is rejected.

### sftp.ignoreCheck
If set, the remote size of the file is not checked after an upload has been completed. If not set, the remote size of the uploaded file is checked and compared against the size of the source file.

### sftp.ignoreMkdirsCmdErrors
If set, ignore any error occurring during the execution of the command specified in "sftp.preMkdirsCmd" or "sftp.postMkdirsCmd".

### sftp.kex
Allow specifying the key exchange algorithms to allow (e.g. "ecdh-sha2-nistp256,ecdh-sha2-nistp384"). The list of valid algorithms can be found at http://www.jcraft.com/jsch/README (multiple algorithms can be specified using the columns separator). By default all supported algorithms are allowed.

### sftp.listMaxDirs
Specify the depth level when listing sub-directories.

### sftp.listMaxThreads
Specify the maximum concurrent connections allowed for listing sub-directories.

### sftp.listMaxWaiting
Set the upper limit for the capacity of the queue handling requests for listing sub-directories. Attempt to add elements beyond the specified capacity will block until a listing has completed.

### sftp.listRecursive
Allow listing sub-directories recursively.

### sftp.listenAddress
Allow specifying the source address used by the SFTP client when connecting to the remote SFTP server. By default, the system will pick up a valid local address.

### sftp.login
Allow setting the login while logging into the remote SFTP server. This is overwriting the login set through the interface.

### sftp.mac
Allow specifying the Message Authentication Code (MAC) algorithms to allow (e.g. "hmac-md5,hmac-md5-96,hmac-sha1,hmac-sha1-96"). The list of valid algorithms can be found at http://www.jcraft.com/jsch/README (multiple algorithms can be specified using the columns separator). By default all supported algorithms are allowed.

### sftp.md5Ext
Configure the extension used for the checksum sidecar file when requesting a checksum with "ectrans.createChecksum". Only applied when "ectrans.checksumAlgorithm" is "MD5" (the default) and "ectrans.checksumExt" is not set; for other algorithms, use "ectrans.checksumExt" instead, or leave both unset to use the algorithm's default extension (e.g. ".sha256").

### sftp.mkdirs
Allow creating the directory named by the target pathname, including any necessary but non-existent parent directories.

### sftp.mkdirsCmdIndex
When using the "sftp.preMkdirsCmd" and "sftp.postMkdirsCmd" options, this index allow selecting the directories for which a command should be triggered. For example, if the directory is "/home/uid/test/data/out/bin", an index of 3 will make sure the SFTP client start the "preMkdirsCmd" and/or "postMkdirsCmd" commands for the "home", "uid" and "test" directories. If the index is negative then the selection start from the end of the path instead of the beginning. In the previous example it would make sure the SFTP client start the "preMkdirsCmd" and/or "postMkdirsCmd" commands for the "data", "out" and "bin" directories. Please note that the full path is taken into account as defined in the directory field. To define a home directory that should not be taken into account in this process, it should be defined through the "sftp.cwd" option.

### sftp.mksuffix
If set, the SFTP client will generate a random suffix for the "sftp.usetmp" option with 3 characters (e.g. ".3te"). If this option is used then the "sftp.prefix" and "sftp.suffix" options are ignored.

### sftp.options
Allows configuring various available parameters within the underlying SFTP implementation, as detailed in the JSFTP documentation. Any parameters specified here can potentially override settings from other options, as this particular one takes precedence (e.g. "PubkeyAcceptedAlgorithms=ssh-dss"). Multiple parameters can be set across multiple lines.

### sftp.passPhrase
The passphrase necessary to access the private key when the "sftp.privateKey" or "sftp.privateKeyFile" option is used. This option is only required if the private key is protected.

### sftp.password
Allow setting the password while logging into the remote SFTP server. This is overwriting the password set through the interface.

### sftp.port
Allow specifying the port number of the remote SFTP server to connect to.

### sftp.postMkdirsCmd
Allow issuing an SSH command on the remote SSH server right after creating a directory (multiple commands can be specified using the semi columns separator). The parameter "$dirname" can be introduced in the commands and it gives the name of the directory just created (including all the parent directories). The parameter "$uid" can also be introduced, and it gives the login name. Example: sftp.postMkdirsCmd="chmod 0755 $dirname".

### sftp.preMkdirsCmd
Allow issuing an SSH command on the remote SSH server right before creating a directory (multiple commands can be specified using the semi columns separator). The parameter "$dirname" can be introduced in the commands and it gives the name of the directory to create (including all the parent directories). The parameter "$uid" can also be introduced, and it gives the login name.

### sftp.preferredAuthentications
Allow specifying the list of supported authentication methods (e.g. "password,publickey,keyboard-interactive").

### sftp.prefix
When using the "sftp.usetmp" option, this option allow setting the prefix to use for the temporary file name (e.g. ".").

### sftp.privateKey
Adds a private key to be used for public-key authentication. The private key should be in the PEM or OPENSSH format.

### sftp.privateKeyFile
Adds a private key to be used for public-key authentication. The private key should be in the PEM format in a file accessible from the ECaccess Gateway (the file permissions should be set accordingly). This option contains the name of the file (e.g. "/home/uid/.ssh/mykey.pem"). If both options, "sftp.privateKeyFile" and "sftp.privateKey" are defined, then the latest will be ignored.

### sftp.properties
Allow setting options for the HTTP client used to interact with the Web service defined in the context of the "sftp.allocate" and "sftp.commit" options. Supported keys: "connectTimeout" (ms, used for both connect and request timeout, e.g. "connectTimeout=60000"), "proxyHost", "proxyPort", "bypassHostnameVerification" (true/false). Example: "connectTimeout=60000;proxyHost=proxy.example.com;proxyPort=8080".

### sftp.serverAliveCountMax
Used to set the maximum number of server-alive messages that can be sent without a reply from the server. This method is related to the SSH protocol keep-alive mechanism.

### sftp.serverAliveInterval
Used to define the interval between consecutive "server-alive" messages sent by the client to the server. These messages serve as a means to maintain the liveliness of the SSH connection.

### sftp.serverHostKey
Allow specifying the host key type to allow (e.g. "ssh-dss,ssh-rsa,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,ecdsa-sha2-nistp521"). The list of valid key types can be found at http://www.jcraft.com/jsch/README (multiple algorithms can be specified using the columns separator). By default all supported key types are allowed.

### sftp.sessionTimeOut
This value is used as the socket timeout parameter, and also as the default connection timeout. The value must be &gt; 0. A timeout of zero is interpreted as an infinite timeout.

### sftp.suffix
When using the "sftp.usetmp" option, this option allow setting the suffix to use for the temporary file name (e.g. ".tmp").

### sftp.useWriteFlush
When this option is enabled, it applies a workaround to ensure that the data written to the SFTP server is promptly flushed to the underlying filesystem. This workaround is particularly useful in cases where immediate flushing of writes is necessary, such as when writing critical data or when ensuring data integrity. However, this workaround may not be necessary or desirable in all situations. Therefore, you have the option to disable it if you do not require the behavior it provides or if it causes compatibility issues with the SFTP servers.

### sftp.usecleanpath
When using the "sftp.mkdirs" command this option allow forcing the SFTP client to fix directory pathnames (e.g. remove multiple instances of /).

### sftp.usetmp
Force using a temporary name when transmitting a file to the remote SFTP server. Once the transmission has completed successfully, the file is renamed with its final target name. The temporary file name is by default the file name with the ".tmp" suffix concatenated to it, however this behavior can be customized with the "sftp.mksuffix", "sftp.prefix" and "sftp.suffix" options.

## Test Options

These options help fine-tune the test transfer module and are accessible via the host editor.

### test.bytesPerSec
Define the number of bytes per second when simulating a "put" and "copy".

### test.delay
Specify the amount of time to wait before starting a "close", "connect", "copy", "del", "put" and "size" request.

### test.errorsFrequency
Specify the frequency of simulated errors. When a consecutive number of successful data transmissions reaches this count, a new error is generated.

## Upload Options

These options help fine-tune the data upload process for the underlying dissemination host and are accessible via the dissemination host editor.

### upload.interruptSlow
Terminate slow data transmissions upon reaching the specified maximum duration in "upload.maximumDuration" or the minimum rate defined in "upload.minimumRate".

### upload.maximumDuration
Maximum duration allowed for a data transmission.

### upload.minimumDuration
Minimum duration before starting to check the transfer rate and maximum duration allowed.

### upload.minimumRate
Minimum rate allowed for a data transmission.

### upload.rateThrottling
Maximum rate allowed for a data transmission.

## Webdav Options

These options help fine-tune the WebDAV transfer module (webdav) and are accessible via the host editor.

### webdav.connectTimeout
Allow specifying the timeout for establishing a connection to the remote WebDAV server. A value of zero is interpreted as an infinite timeout. The default value is 30 seconds.

### webdav.lockOwner
Allow specifying the owner string recorded in the WebDAV write lock request (RFC 4918). This value is used to identify the lock requestor and is visible to other clients that inspect the lock. The default value is "ecpds".

### webdav.lockTimeout
Allow specifying the duration in seconds for which a WebDAV write lock is requested from the server (RFC 4918). A value of zero requests an infinite lock. The effective lock duration may be shorter if the server enforces its own maximum. This option is only relevant when "webdav.useLock" is enabled.

### webdav.mkdirs
Allow creating the directory named by the target pathname, including any necessary but non-existent parent directories, by issuing MKCOL requests for each missing directory component. When this option is disabled and the target directory does not exist, the upload will fail.

### webdav.password
Allow setting the password used when authenticating with the remote WebDAV server using HTTP Basic authentication. This is overwriting the password set through the interface.

### webdav.path
Allow specifying the base path on the WebDAV server to which all file operations are relative (e.g. "/webdav/data"). The path is prepended to every resource URL constructed by the WebDAV client. Defaults to "/".

### webdav.port
Allow specifying the port number of the remote WebDAV server to connect to. The default is 443 when using HTTPS and 80 when using HTTP.

### webdav.proxy
Allow specifying an HTTP proxy server through which all WebDAV requests are routed, in the format "host:port" (e.g. "proxy.example.com:3128"). By default no proxy is used.

### webdav.scheme
Allow specifying the URL scheme used to connect to the remote WebDAV server. Accepted values are "https" (default) and "http". When using HTTPS the "webdav.sslValidation" option controls whether the server certificate is validated.

### webdav.socketTimeout
Allow specifying the timeout for waiting for data on an established connection to the remote WebDAV server. A value of zero is interpreted as an infinite timeout. The default value is 300 seconds.

### webdav.sslValidation
When set, the SSL certificate presented by the remote WebDAV server is validated against the trusted certificate store. When not set, certificate validation is disabled and the connection proceeds regardless of the certificate presented. Disabling validation is not recommended in production environments.

### webdav.supportedProtocols
Allow restricting the TLS protocol versions accepted when connecting to a WebDAV server over HTTPS (e.g. "TLSv1.2,TLSv1.3"). Multiple versions can be specified using the comma separator. By default all supported TLS versions are allowed.

### webdav.useLock
When enabled, the WebDAV client requests an exclusive write lock (RFC 4918 LOCK request) on the target resource before uploading and releases the lock (UNLOCK request) after the upload completes. This prevents concurrent writes from other clients. The lock duration is controlled by "webdav.lockTimeout" and the recorded owner by "webdav.lockOwner".

### webdav.username
Allow setting the login used when authenticating with the remote WebDAV server using HTTP Basic authentication. This is overwriting the login set through the interface.

