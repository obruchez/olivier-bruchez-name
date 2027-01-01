package util

import scala.util.Random

/** Where each image of a mosaic goes. A mosaic is always a full rectangle, and no image is cropped:
  * the rectangles keep the proportions of their images.
  *
  * With few images, a collage: the images are placed freely, and those with more weight (the best
  * rated) come out larger. With more images, rows that all go from one side to the other, in the
  * order given (the order of the year).
  *
  * The sizes are in CSS pixels, for a page whose text column is `PageWidth` wide.
  */
object Mosaic {

  /** @param aspect
    *   width / height of the image
    * @param weight
    *   the share of the surface the image asks for, in a collage
    */
  case class Tile(aspect: Double, weight: Double = 1.0)

  /** @param index
    *   which tile, by its position in the tiles given
    */
  case class Box(index: Int, x: Double, y: Double, width: Double, height: Double)

  case class Layout(width: Double, height: Double, boxes: Seq[Box])

  /** Up to this number of images, a collage; above, rows. */
  val CollageLimit = 12

  val PageWidth = 860.0
  // A mosaic is as wide as the page, unless that makes it higher than wide: a lone upright poster
  // is not shown as large as the page
  private val MinShape = 1.0
  private val LoneHeight = 230.0
  // The height images are given in rows, as far as full rows allow
  private val MaxHeight = 200.0
  // A mosaic in rows can be this many times flatter than the shape wanted, and no more
  private val MaxFlatness = 1.8

  def layout(tiles: Seq[Tile]): Layout =
    if (tiles.isEmpty) Layout(0, 0, Seq())
    else if (tiles.size <= CollageLimit) collage(tiles)
    else rows(tiles)

  // The more images, the less wide the picture: the images stay readable once it is opened large
  private def shape(count: Int): Double =
    if (count <= 150) 16.0 / 9 else if (count <= 500) 4.0 / 3 else 1.0

  // ---------- Rows ----------

  /** The breaks that keep the rows nearest to the target height, every row being full.
    *
    * @return
    *   the index of the first tile of each row
    */
  private def breaks(aspects: IndexedSeq[Double], target: Double): Seq[Int] = {
    val count = aspects.size
    val sums = aspects.scanLeft(0.0)(_ + _)
    val cost = Array.fill(count + 1)(Double.MaxValue)
    val from = new Array[Int](count + 1)
    cost(0) = 0

    for (end <- 1 to count) {
      var start = end - 1
      var goOn = true

      while (start >= 0 && goOn) {
        val height = PageWidth / (sums(end) - sums(start))

        // Rows only get lower from here
        if (height < target * 0.5) goOn = false
        else {
          if (cost(start) != Double.MaxValue) {
            val candidate = cost(start) + (height - target) * (height - target)
            if (candidate < cost(end)) {
              cost(end) = candidate
              from(end) = start
            }
          }
          start -= 1
        }
      }

      // A single image wider than the page allows: it takes a row of its own
      if (cost(end) == Double.MaxValue) {
        cost(end) = cost(end - 1)
        from(end) = end - 1
      }
    }

    Iterator.iterate(count)(from(_)).takeWhile(_ > 0).map(from(_)).toSeq.reverse
  }

  private def rows(tiles: Seq[Tile]): Layout = {
    val aspects = tiles.map(_.aspect).toIndexedSeq
    val wanted = math.min(MaxHeight, PageWidth / math.sqrt(shape(tiles.size) * aspects.sum))

    // Several target heights give several numbers of rows: the one with the most even rows wins
    val candidates = (-14 to 14).map { step =>
      val starts = breaks(aspects, wanted * math.pow(1.07, step))
      val ends = starts.drop(1) :+ aspects.size
      val heights = starts.zip(ends).map { case (start, end) =>
        PageWidth / aspects.slice(start, end).sum
      }
      val mean = heights.sum / heights.size
      // Images that would be too high count as if they were shown smaller
      val scale = math.min(1.0, wanted / mean)
      val score =
        2.5 * (heights.max / heights.min - 1) +
          math.abs(math.log(mean * scale / wanted)) +
          // A picture higher than wide reads badly on a page
          3 * math.max(0.0, math.log(1.3 / (PageWidth / heights.sum))) +
          // A few very low rows: the images are too small
          3 * math.max(
            0.0,
            math.log(PageWidth / heights.sum / (MaxFlatness * shape(tiles.size)))
          )

      (score, starts, heights)
    }

    val (_, starts, heights) = candidates.minBy(_._1)
    val tops = heights.scanLeft(0.0)(_ + _)

    val boxes =
      starts.zip(starts.drop(1) :+ aspects.size).zipWithIndex.flatMap { case ((start, end), row) =>
        val lefts = aspects.slice(start, end).scanLeft(0.0)(_ + _ * heights(row))

        (start until end).map { index =>
          Box(index, lefts(index - start), tops(row), aspects(index) * heights(row), heights(row))
        }
      }

    Layout(PageWidth, heights.sum, boxes)
  }

  // ---------- Collage ----------

  // A tree of cuts: two parts side by side, or one above the other; a leaf is a place for an image
  private sealed trait Node
  private case class Place(position: Int) extends Node
  private case class Cut(sideBySide: Boolean, first: Node, second: Node) extends Node

  private case class Measure(score: Double, aspect: Double, error: Double, wrong: Int)

  private def collage(tiles: Seq[Tile]): Layout = {
    val count = tiles.size
    val aspects = tiles.map(_.aspect).toArray
    val weights = tiles.map(_.weight).toArray
    val totalWeight = weights.sum
    val wantedShape = shape(count)
    // Always the same collage for the same images
    val random = new Random(1)

    def tree(from: Int, until: Int): Node =
      if (until - from == 1) Place(from)
      else {
        val shift = if (until - from > 3) random.nextInt(4) match {
          case 0 => -1
          case 1 => 1
          case _ => 0
        }
        else 0
        val middle = (from + until) / 2 + shift

        Cut(random.nextBoolean(), tree(from, middle), tree(middle, until))
      }

    // order(position) is the tile at that place
    def aspect(node: Node, order: Array[Int]): Double =
      node match {
        case Place(position)           => aspects(order(position))
        case Cut(true, first, second)  => aspect(first, order) + aspect(second, order)
        case Cut(false, first, second) =>
          1 / (1 / aspect(first, order) + 1 / aspect(second, order))
      }

    def place(
        node: Node,
        order: Array[Int],
        x: Double,
        y: Double,
        width: Double,
        height: Double,
        boxes: Array[Box]
    ): Unit =
      node match {
        case Place(position) =>
          boxes(order(position)) = Box(order(position), x, y, width, height)
        case Cut(sideBySide, first, second) =>
          val firstAspect = aspect(first, order)
          val secondAspect = aspect(second, order)

          if (sideBySide) {
            place(first, order, x, y, firstAspect * height, height, boxes)
            place(second, order, x + firstAspect * height, y, secondAspect * height, height, boxes)
          } else {
            place(first, order, x, y, width, width / firstAspect, boxes)
            place(second, order, x, y + width / firstAspect, width, width / secondAspect, boxes)
          }
      }

    def measure(node: Node, order: Array[Int]): Measure = {
      val whole = aspect(node, order)
      val boxes = new Array[Box](count)
      place(node, order, 0, 0, whole, 1, boxes)

      val surfaces = boxes.map(box => box.width * box.height)
      val total = surfaces.sum
      // How far the surfaces are from the shares the weights ask for
      val error = (0 until count).map { index =>
        math.abs(math.log((surfaces(index) / total) / (weights(index) / totalWeight)))
      }.sum / count
      // An image must not come out larger than one with more weight
      val wrong = (for {
        one <- 0 until count
        other <- 0 until count
        if weights(one) > weights(other) && surfaces(one) < surfaces(other) * 1.05
      } yield 1).sum
      // Any shape near the wanted one is fine
      val shapeError = math.max(0.0, math.abs(math.log(whole / wantedShape)) - 0.25)

      Measure(error + 0.6 * wrong + 1.5 * shapeError, whole, error, wrong)
    }

    var best: Option[(Measure, Node, Array[Int])] = None
    var trial = 0
    val trials = if (count > 2) 4000 else 4

    // Good enough: the surfaces follow the weights, in a picture of about the wanted shape
    while (trial < trials && !best.exists(_._1.score < 0.12)) {
      val node = tree(0, count)
      val order = random.shuffle((0 until count).toList).toArray
      var current = measure(node, order)
      var improved = true

      // Two images change places as long as it helps
      while (improved) {
        improved = false

        for (one <- 0 until count; other <- one + 1 until count) {
          def swap(): Unit = {
            val kept = order(one)
            order(one) = order(other)
            order(other) = kept
          }

          swap()
          val swapped = measure(node, order)

          if (swapped.score < current.score - 1e-9) {
            current = swapped
            improved = true
          } else swap()
        }
      }

      if (best.forall(_._1.score > current.score)) best = Some((current, node, order.clone))
      trial += 1
    }

    val (found, node, order) = best.get
    val width =
      // A lone image is no mosaic: it keeps a modest size
      if (count == 1) math.min(PageWidth, LoneHeight * found.aspect)
      else PageWidth * math.min(1.0, found.aspect / MinShape)
    val height = width / found.aspect
    val boxes = new Array[Box](count)
    place(node, order, 0, 0, width, height, boxes)

    Layout(width, height, boxes.toSeq)
  }
}
