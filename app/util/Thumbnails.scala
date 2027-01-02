package util

import play.api.Logging

import java.awt.image.BufferedImage
import java.awt.{Color, Image}
import java.io.{ByteArrayOutputStream, InputStream}
import java.net.HttpURLConnection
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, Paths, StandardCopyOption}
import java.security.MessageDigest
import java.util.concurrent.{
  ArrayBlockingQueue,
  BlockingQueue,
  ConcurrentHashMap,
  LinkedBlockingQueue,
  ThreadPoolExecutor,
  TimeUnit
}
import javax.imageio.stream.MemoryCacheImageOutputStream
import javax.imageio.{IIOImage, ImageIO, ImageWriteParam}
import scala.concurrent.ExecutionContext
import scala.util.{Failure, Success, Try}

/** Small JPEG versions of the covers, posters and blog images stored (full size) with the data.
  *
  * A thumbnail is made the first time it is needed, then kept in memory and, when a directory is
  * configured (thumbnails.directory), on disk: a restart then finds it again instead of fetching
  * and resizing the original once more. Each thumbnail found on disk is checked against its
  * original once per run, in the background, so that a replaced image ends up replaced here too. It
  * is checked again when the images of its entry change in the list (see [[refresh]]).
  *
  * A browser keeps a thumbnail for a month, and a replaced image often keeps its file name. So the
  * address of a thumbnail carries a signature of the state of its original (see [[signature]]): a
  * new image has a new address.
  */
object Thumbnails extends Logging {

  /** A family of images: where they are under the data directory, and how they are served.
    *
    * @param height
    *   the image also fits in this height, when there is one
    * @param inMemory
    *   false for images too large to be all kept in memory: they are read from the disk each time
    */
  case class Kind(
      directory: String,
      validPath: scala.util.matching.Regex,
      width: Int,
      quality: Float,
      height: Option[Int] = None,
      inMemory: Boolean = true
  )

  // No "?", "#" or "%" in the file names: they would be read as a query or a fragment when the image
  // is fetched, giving endless names (and cache entries) for one image

  // <list directory>/<file name>; displayed at about 70 CSS pixels wide: enough for dense screens
  val Covers: Kind =
    Kind("images", """[a-z]+/[^/\\?#%]+\.(?i:jpe?g|png|gif)""".r, width = 220, quality = 0.82f)

  // The same images as the covers, as the viewer shows them: as large as a screen
  val Pictures: Kind =
    Covers.copy(width = 1600, height = Some(1600), quality = 0.85f, inMemory = false)

  // <year>/<month>/<file name>; at most as wide as the text column on a dense screen
  val BlogImages: Kind =
    Kind(
      "blog/images",
      """\d{4}/\d{2}/[^/\\?#%]+\.(?i:jpe?g|png|gif)""".r,
      width = 1400,
      quality = 0.86f
    )

  // More than the number of images in the data, so that the cache cannot grow without bound
  private val MaxThumbnails = 10000
  // Only thumbnails that are not in memory yet wait in the queue
  private val MaxWaitingRequests = 2000

  private val ConnectTimeoutMs = 10000
  private val ReadTimeoutMs = 30000

  private val memory = new ConcurrentHashMap[String, Array[Byte]]()
  // Thumbnails known to match their original, as far as this run is concerned
  private val checked = ConcurrentHashMap.newKeySet[String]()
  // By thumbnail: the state of the original it was made from
  private val madeFrom = new ConcurrentHashMap[String, String]()
  // By original: its newest known state
  private val newest = new ConcurrentHashMap[String, String]()

  private def executionContext(name: String, queue: BlockingQueue[Runnable]): ExecutionContext =
    ExecutionContext.fromExecutor(
      new ThreadPoolExecutor(
        4,
        4,
        0L,
        TimeUnit.MILLISECONDS,
        queue,
        (runnable: Runnable) => {
          val thread = new Thread(runnable, name)
          thread.setDaemon(true)
          thread
        }
      )
    )

  /** Fetching and resizing block: keep them away from the threads that serve pages. A full queue
    * rejects the task.
    */
  val requestContext: ExecutionContext =
    executionContext("thumbnails", new ArrayBlockingQueue[Runnable](MaxWaitingRequests))

  // Warm-up and checks have their own threads, so that a visitor never waits behind them
  private val backgroundContext: ExecutionContext =
    executionContext("thumbnails-background", new LinkedBlockingQueue[Runnable]())

  // The mosaics made from the thumbnails are kept there too
  private[util] lazy val directory: Option[Path] =
    Configuration.string("thumbnails.directory").map(_.trim).filter(_.nonEmpty).flatMap { name =>
      Try(Files.createDirectories(Paths.get(name))) match {
        case Success(path) if Files.isWritable(path) =>
          logger.info(s"Thumbnails kept in $path")
          Some(path)
        case Success(path) =>
          logger.warn(s"Thumbnails kept in memory only: $path is not writable")
          None
        case Failure(throwable) =>
          logger.warn(s"Thumbnails kept in memory only: ${throwable.getMessage}")
          None
      }
    }

  def key(kind: Kind, path: String): String = s"${kind.directory}/$path"

  // One original can have several thumbnails (its cover, its picture for the viewer)
  private def id(key: String, kind: Kind): String = s"$key|${kind.width}"

  /** The newest known state of the original of an image, short enough for an address: None until
    * one of its thumbnails has been made or read. Does not block.
    */
  def signature(kind: Kind, path: String): Option[String] = Option(newest.get(key(kind, path)))

  /** Whether the thumbnail served now was made from the original in that state. */
  def madeFrom(key: String, kind: Kind, signature: String): Boolean =
    signature == madeFrom.get(id(key, kind))

  /** Checks these images against their originals again: their entry has changed in its list, so one
    * of them may have been replaced under the same name.
    */
  def refresh(paths: Seq[String]): Unit =
    for {
      path <- paths.distinct
      kind <- Seq(Covers, Pictures)
    } backgroundContext.execute { () =>
      val key = this.key(kind, path)

      // A picture that was never asked for is simply made when it is
      if (kind.inMemory || directory.exists(path => Files.exists(thumbnailFile(path, key, kind))))
        update(key, kind)
      ()
    }

  private def signatureOf(version: String): String =
    MessageDigest
      .getInstance("SHA-1")
      .digest(version.getBytes(UTF_8))
      .take(4)
      .map("%02x".format(_))
      .mkString

  // A thumbnail read from the disk: its original may have changed since
  private def found(key: String, kind: Kind): Unit =
    if (!madeFrom.containsKey(id(key, kind)))
      versionOnDisk(key, kind).map(signatureOf).foreach { signature =>
        madeFrom.putIfAbsent(id(key, kind), signature)
        newest.putIfAbsent(key, signature)
      }

  // A thumbnail known to match its original in this state
  private def matches(key: String, kind: Kind, version: Option[String]): Unit =
    version.map(signatureOf) match {
      case Some(signature) =>
        madeFrom.put(id(key, kind), signature)
        newest.put(key, signature)
      case None =>
        // The source does not tell one state of the original from the next
        madeFrom.remove(id(key, kind))
        newest.remove(key)
    }

  /** The thumbnail if it is in memory: does not block. */
  def cached(key: String, kind: Kind): Option[Array[Byte]] = Option(memory.get(id(key, kind)))

  /** The thumbnail, read from the disk or made from its original if need be: blocks. */
  def get(key: String, kind: Kind): Option[Array[Byte]] =
    cached(key, kind).orElse {
      fromDisk(key, kind) match {
        case Some(bytes) =>
          remember(key, kind, bytes)
          found(key, kind)
          if (checked.add(id(key, kind)))
            backgroundContext.execute(() => { update(key, kind); () })
          Some(bytes)
        case None =>
          update(key, kind)
      }
    }

  /** Gets these thumbnails ready in the background, and checks those that were already on disk. */
  def warmUp(keys: Seq[String], kind: Kind): Unit =
    keys.distinct.filterNot(key => checked.contains(id(key, kind))).foreach { key =>
      backgroundContext.execute { () =>
        if (checked.add(id(key, kind))) {
          fromDisk(key, kind).foreach { bytes =>
            remember(key, kind, bytes)
            found(key, kind)
          }
          update(key, kind)
          ()
        }
      }
    }

  private def remember(key: String, kind: Kind, bytes: Array[Byte]): Unit =
    if (kind.inMemory && memory.size < MaxThumbnails) memory.put(id(key, kind), bytes)

  /** Makes the thumbnail again if there is none or if its original has changed.
    *
    * @return
    *   the thumbnail, new or not; the previous one if the original cannot be read
    */
  private def update(key: String, kind: Kind): Option[Array[Byte]] = {
    val current = cached(key, kind).orElse(fromDisk(key, kind))
    val currentVersion = current.flatMap(_ => versionOnDisk(key, kind))

    Try(fetch(key, currentVersion).map { case (original, version) =>
      (resized(original, kind), version)
    }) match {
      case Success(Some((bytes, version))) =>
        toDisk(key, kind, bytes, version)
        memory.remove(id(key, kind))
        remember(key, kind, bytes)
        matches(key, kind, version)
        checked.add(id(key, kind))
        Some(bytes)
      case Success(None) =>
        matches(key, kind, currentVersion)
        checked.add(id(key, kind))
        current
      case Failure(throwable) =>
        logger.warn(s"No thumbnail for $key: ${throwable.getMessage}")
        current
    }
  }

  /** Reads the original, unless it is still at the given version.
    *
    * @return
    *   the image and its version (what tells one state of the original from the next), or None if
    *   the original has not changed
    */
  private def fetch(
      key: String,
      currentVersion: Option[String]
  ): Option[(BufferedImage, Option[String])] = {
    val connection = Configuration.baseUrlWithFile(key).get.openConnection()
    connection.setConnectTimeout(ConnectTimeoutMs)
    connection.setReadTimeout(ReadTimeoutMs)

    def image(input: InputStream): BufferedImage =
      try Option(ImageIO.read(input)).getOrElse(sys.error("unsupported image format"))
      finally input.close()

    connection match {
      case http: HttpURLConnection =>
        try {
          currentVersion.foreach(http.setRequestProperty("If-None-Match", _))

          http.getResponseCode match {
            case HttpURLConnection.HTTP_NOT_MODIFIED => None
            case HttpURLConnection.HTTP_OK           =>
              Some((image(http.getInputStream), Option(http.getHeaderField("ETag"))))
            case code => sys.error(s"HTTP $code")
          }
        } finally http.disconnect()
      case other =>
        // A local file: the stream has to be opened for the headers to be known
        val input = other.getInputStream
        val version = s"${other.getLastModified}-${other.getContentLengthLong}"

        if (currentVersion.contains(version)) {
          input.close()
          None
        } else
          Some((image(input), Some(version)))
    }
  }

  private def resized(original: BufferedImage, kind: Kind): Array[Byte] = {
    // Never larger than the original, and within the height of the kind when it has one
    val scale = Seq(
      1.0,
      kind.width.toDouble / original.getWidth,
      kind.height.fold(1.0)(_.toDouble / original.getHeight)
    ).min
    val width = math.max(1, math.round(original.getWidth * scale).toInt)
    val height = math.max(1, math.round(original.getHeight * scale).toInt)

    // White background: JPEG has no transparency
    val thumbnail = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val graphics = thumbnail.createGraphics()
    try {
      graphics.setColor(Color.WHITE)
      graphics.fillRect(0, 0, width, height)
      graphics.drawImage(original.getScaledInstance(width, height, Image.SCALE_SMOOTH), 0, 0, null)
    } finally graphics.dispose()

    encoded(thumbnail, kind.quality)
  }

  /** The image as a JPEG file. */
  private[util] def encoded(image: BufferedImage, quality: Float): Array[Byte] = {
    val output = new ByteArrayOutputStream()
    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    val parameters = writer.getDefaultWriteParam
    parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT)
    parameters.setCompressionQuality(quality)

    val imageOutput = new MemoryCacheImageOutputStream(output)
    try {
      writer.setOutput(imageOutput)
      writer.write(null, new IIOImage(image, null, null), parameters)
    } finally {
      writer.dispose()
      imageOutput.close()
    }

    output.toByteArray
  }

  // On disk: <name>.jpg for the thumbnail and <name>.version for the version of its original. The
  // name depends on the size and quality too, so that changing them here makes new thumbnails.
  private def fileName(key: String, kind: Kind): String =
    MessageDigest
      .getInstance("SHA-1")
      .digest(
        (s"$key|${kind.width}|${kind.quality}" + kind.height.fold("")("|" + _)).getBytes(UTF_8)
      )
      .map("%02x".format(_))
      .mkString

  private def thumbnailFile(path: Path, key: String, kind: Kind): Path =
    path.resolve(fileName(key, kind) + ".jpg")

  private def versionFile(path: Path, key: String, kind: Kind): Path =
    path.resolve(fileName(key, kind) + ".version")

  private def fromDisk(key: String, kind: Kind): Option[Array[Byte]] =
    directory.flatMap { path =>
      Try(Files.readAllBytes(thumbnailFile(path, key, kind))).toOption.filter(_.nonEmpty)
    }

  private def versionOnDisk(key: String, kind: Kind): Option[String] =
    directory.flatMap { path =>
      Try(new String(Files.readAllBytes(versionFile(path, key, kind)), UTF_8)).toOption
        .filter(_.nonEmpty)
    }

  private def toDisk(key: String, kind: Kind, bytes: Array[Byte], version: Option[String]): Unit =
    directory.foreach { path =>
      // Written under another name, then renamed: a thumbnail on disk is always a whole one
      def write(file: Path, content: Array[Byte]): Unit = {
        val temporary = Files.createTempFile(path, "thumbnail", ".tmp")
        try {
          Files.write(temporary, content)
          Files.move(
            temporary,
            file,
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE
          )
        } finally Files.deleteIfExists(temporary)
      }

      Try {
        // Without its version, a thumbnail is simply made again at the next check
        Files.deleteIfExists(versionFile(path, key, kind))
        write(thumbnailFile(path, key, kind), bytes)
        version.foreach(version => write(versionFile(path, key, kind), version.getBytes(UTF_8)))
      } match {
        case Success(_)         =>
        case Failure(throwable) =>
          logger.warn(s"Thumbnail for $key not written to disk: ${throwable.getMessage}")
      }
    }
}
