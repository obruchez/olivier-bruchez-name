package util

import play.api.Logging

import java.awt.image.BufferedImage
import java.awt.{Color, RenderingHints}
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path, StandardCopyOption}
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import scala.jdk.CollectionConverters._
import scala.util.Try

/** Mosaics of the covers and posters of a list (the movies of a year, every book...), as one JPEG
  * image made on request: see [[Mosaic]] for where each image goes.
  *
  * A mosaic is made from the thumbnails of [[Thumbnails]], then kept in memory and, when the
  * thumbnails have a directory, on disk. It is known by a signature of what it shows: when an entry
  * is added to a list, or an image replaced, the signature changes and a new mosaic is made.
  */
object Mosaics extends Logging {

  /** @param image
    *   relative to the images directory, e.g. "books/Le Horla.jpg"
    * @param weight
    *   see [[Mosaic.Tile]]
    */
  case class Entry(image: String, weight: Double = 1.0)

  /** A mosaic as a page shows it.
    *
    * @param signature
    *   changes when the mosaic does: goes in its address, so that browsers can keep it for long
    * @param width
    *   in CSS pixels, like the height
    * @param images
    *   how many images the mosaic is made of
    */
  case class Plan(signature: String, width: Int, height: Int, images: Int)

  // To be changed with the layout or the drawing: older mosaics are then made again
  private val Version = "6"
  private val Quality = 0.86f
  // In image pixels: a small image of a large mosaic is at least this high, as far as MaxWidth allows
  private val ReadableHeight = 150.0
  private val MaxWidth = 4000.0
  // Screens with two image pixels per CSS pixel
  private val MinScale = 2.0
  // Above this width in image pixels, the cover (220 wide) is not enough: the picture is used
  private val CoverLimit = 240

  private val MaxMemoryBytes = 96L * 1024 * 1024
  private val MaxFilesOnDisk = 600

  private case class Source(entry: Entry, aspect: Double, mark: Int)
  private case class Prepared(signature: String, sources: Seq[Source], layout: Mosaic.Layout)

  // width / height of a cover, by image and size of its thumbnail in bytes
  private val aspects = new ConcurrentHashMap[(String, Int), java.lang.Double]()
  private val layouts = new ConcurrentHashMap[String, Mosaic.Layout]()
  private val locks = new ConcurrentHashMap[String, Object]()
  // Most recently used last
  private val memory = new java.util.LinkedHashMap[String, Array[Byte]](16, 0.75f, true)

  private def cover(image: String): Option[Array[Byte]] =
    Thumbnails.get(Thumbnails.key(Thumbnails.Covers, image), Thumbnails.Covers)

  private def aspect(image: String, bytes: Array[Byte]): Option[Double] =
    Option(aspects.get((image, bytes.length))).map(_.doubleValue).orElse {
      val input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))

      // Only the header of the image is read
      Try {
        val reader = ImageIO.getImageReaders(input).next()
        try {
          reader.setInput(input)
          reader.getWidth(0).toDouble / reader.getHeight(0)
        } finally reader.dispose()
      }.toOption.filter(value => value > 0 && !value.isInfinite).map { value =>
        if (aspects.size > 20000) aspects.clear()
        aspects.put((image, bytes.length), value)
        value
      }
    }

  private def sha1(text: String): String =
    MessageDigest.getInstance("SHA-1").digest(text.getBytes(UTF_8)).map("%02x".format(_)).mkString

  // The entries whose image can be had, where they go, and the signature of the whole: blocks
  private def prepared(entries: Seq[Entry]): Option[Prepared] = {
    val sources = entries.flatMap { entry =>
      for {
        bytes <- cover(entry.image)
        aspect <- aspect(entry.image, bytes)
      } yield Source(entry, aspect, bytes.length)
    }

    Option(sources).filter(_.nonEmpty).map { sources =>
      val signature = sha1(
        Version + sources
          .map(source => s"${source.entry.image}|${source.entry.weight}|${source.mark}")
          .mkString("\n")
      )

      if (layouts.size > 5000) layouts.clear()
      val layout = layouts.computeIfAbsent(
        signature,
        _ => Mosaic.layout(sources.map(source => Mosaic.Tile(source.aspect, source.entry.weight)))
      )

      Prepared(signature, sources, layout)
    }
  }

  /** What a page needs to show the mosaic of these entries, in this order; None when no entry has
    * an image that can be had. Blocks: to be called away from the threads that serve pages.
    */
  def plan(entries: Seq[Entry]): Option[Plan] =
    prepared(entries).map { prepared =>
      Plan(
        prepared.signature.take(10),
        math.round(prepared.layout.width).toInt,
        math.round(prepared.layout.height).toInt,
        prepared.layout.boxes.size
      )
    }

  /** The mosaic of these entries, as a JPEG image. Blocks. */
  def jpeg(entries: Seq[Entry]): Option[Array[Byte]] =
    prepared(entries).flatMap { prepared =>
      // One mosaic is only made once at a time
      locks.computeIfAbsent(prepared.signature, _ => new Object).synchronized {
        try
          remembered(prepared.signature)
            .orElse(fromDisk(prepared.signature))
            .orElse {
              Try(drawn(prepared)).fold(
                throwable => {
                  logger.warn(s"No mosaic: ${throwable.getMessage}")
                  None
                },
                bytes => {
                  toDisk(prepared.signature, bytes)
                  Some(bytes)
                }
              )
            }
            .map { bytes =>
              remember(prepared.signature, bytes)
              bytes
            }
        finally locks.remove(prepared.signature)
      }
    }

  private def drawn(prepared: Prepared): Array[Byte] = {
    val layout = prepared.layout
    val heights = layout.boxes.map(_.height).sorted
    val scale =
      math.max(
        MinScale,
        math.min(MaxWidth / layout.width, ReadableHeight / heights(heights.size / 2))
      )
    def pixels(value: Double): Int = math.round(value * scale).toInt

    val mosaic =
      new BufferedImage(
        math.max(1, pixels(layout.width)),
        math.max(1, pixels(layout.height)),
        BufferedImage.TYPE_INT_RGB
      )
    val graphics = mosaic.createGraphics()

    try {
      graphics.setColor(Color.WHITE)
      graphics.fillRect(0, 0, mosaic.getWidth, mosaic.getHeight)

      layout.boxes.foreach { box =>
        val source = prepared.sources(box.index)
        // The sides are rounded, not the sizes: no gap and no overlap between two images
        val left = pixels(box.x)
        val top = pixels(box.y)
        val width = math.max(1, pixels(box.x + box.width) - left)
        val height = math.max(1, pixels(box.y + box.height) - top)
        val kind = if (width > CoverLimit) Thumbnails.Pictures else Thumbnails.Covers

        Thumbnails
          .get(Thumbnails.key(kind, source.entry.image), kind)
          .orElse(cover(source.entry.image))
          .flatMap(bytes => Option(ImageIO.read(new ByteArrayInputStream(bytes))))
          .foreach(image => graphics.drawImage(scaled(image, width, height), left, top, null))
      }
    } finally graphics.dispose()

    Thumbnails.encoded(mosaic, Quality)
  }

  private def resized(image: BufferedImage, width: Int, height: Int): BufferedImage = {
    val result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val graphics = result.createGraphics()

    try {
      graphics.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION,
        RenderingHints.VALUE_INTERPOLATION_BILINEAR
      )
      graphics.drawImage(image, 0, 0, width, height, null)
    } finally graphics.dispose()

    result
  }

  // Halved as long as it is more than twice too large: in one step, pixels would be skipped
  @scala.annotation.tailrec
  private def scaled(image: BufferedImage, width: Int, height: Int): BufferedImage =
    if (image.getWidth >= width * 2 && image.getHeight >= height * 2)
      scaled(resized(image, image.getWidth / 2, image.getHeight / 2), width, height)
    else resized(image, width, height)

  private def remembered(signature: String): Option[Array[Byte]] =
    memory.synchronized(Option(memory.get(signature)))

  private def remember(signature: String, bytes: Array[Byte]): Unit =
    memory.synchronized {
      memory.put(signature, bytes)

      // The least recently used go first
      val entries = memory.entrySet.iterator
      var total = memory.values.asScala.map(_.length.toLong).sum
      while (total > MaxMemoryBytes && memory.size > 1 && entries.hasNext) {
        total -= entries.next().getValue.length
        entries.remove()
      }
    }

  private def file(directory: Path, signature: String): Path =
    directory.resolve(s"mosaic-$signature.jpg")

  private def fromDisk(signature: String): Option[Array[Byte]] =
    Thumbnails.directory.flatMap { directory =>
      Try(Files.readAllBytes(file(directory, signature))).toOption.filter(_.nonEmpty)
    }

  private def toDisk(signature: String, bytes: Array[Byte]): Unit =
    Thumbnails.directory.foreach { directory =>
      Try {
        // Written under another name, then renamed: a mosaic on disk is always a whole one
        val temporary = Files.createTempFile(directory, "mosaic", ".tmp")
        try {
          Files.write(temporary, bytes)
          Files.move(
            temporary,
            file(directory, signature),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE
          )
        } finally Files.deleteIfExists(temporary)

        // The mosaics of lists that have changed since are of no use: the oldest ones go
        val stream = Files.newDirectoryStream(directory, "mosaic-*.jpg")
        val files =
          try stream.asScala.toList
          finally stream.close()
        if (files.size > MaxFilesOnDisk)
          files
            .sortBy(Files.getLastModifiedTime(_).toMillis)
            .take(files.size - MaxFilesOnDisk * 3 / 4)
            .foreach(Files.deleteIfExists)
      }.failed.foreach { throwable =>
        logger.warn(s"Mosaic not written to disk: ${throwable.getMessage}")
      }
    }
}
