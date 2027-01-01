package controllers

import actors.Cache
import models._
import models.lists._
import play.api.mvc._
import util.Date._
import util.{Mosaics, Thumbnails}

import java.util.concurrent.RejectedExecutionException
import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import scala.util.Try

/** Which entries of a list go in a mosaic, and how a page shows it. */
object ListMosaics {

  /** A mosaic in a page.
    *
    * @param title
    *   what the mosaic shows: "Movies 2026"
    * @param size
    *   width and height in CSS pixels, when the page shows the image itself and not only a link
    * @param lone
    *   made of a single image, which is shown at its own size and not across the page
    */
  case class View(
      url: String,
      title: String,
      size: Option[(Int, Int)] = None,
      lone: Boolean = false
  )

  /** The mosaic of a whole list leaves out what was rated under this (out of 5), unless asked
    * otherwise: what is left is what was liked. Entries without a rating stay.
    */
  val DefaultMinimum = 3.0

  private def rating(item: ListItem): Option[Double] =
    item match {
      case movie: Movie           => movie.rating
      case book: Book             => book.rating
      case exhibition: Exhibition => exhibition.rating
      case play: Play             => play.rating
      case concert: Concert       => concert.rating
      case opera: Opera           => opera.rating
      case ballet: Ballet         => ballet.rating
      case comedyShow: ComedyShow => comedyShow.rating
      case _                      => None
    }

  // In a collage, the best rated come out larger
  private def weight(item: ListItem): Double =
    rating(item) match {
      case Some(rating) if rating >= 4.5 => 3.2
      case Some(rating) if rating >= 4   => 2.0
      case _                             => 1.0
    }

  /** The entries of a mosaic, the oldest first.
    *
    * @param items
    *   the entries of the list, the most recent first
    * @param year
    *   only the entries of this year, when given
    * @param minimum
    *   only the entries rated at least this, and those without a rating
    */
  def entries(
      items: Seq[ListItem],
      year: Option[Int],
      minimum: Option[Double]
  ): Seq[Mosaics.Entry] = {
    val candidates = items.reverse
      .filter(item => !item.next && year.forall(item.date.year.contains))
      .filter(item => minimum.forall(least => rating(item).forall(_ >= least)))
      .flatMap(item => item.mosaicImage.map(Mosaics.Entry(_, weight(item))))
    // The seasons of a show share an image, and a movie can be seen twice: once is enough, where
    // it comes first and with its best rating
    val weights = candidates.groupMapReduce(_.image)(_.weight)(math.max)

    candidates.distinctBy(_.image).map(entry => entry.copy(weight = weights(entry.image)))
  }

  def key(page: Page): Option[String] = Sitemap.listKeys.get(page)

  /** The mosaic of the entries of a year, with its size. Blocks: the thumbnails are read. */
  def ofYear(page: Page, items: Seq[ListItem], year: Int)(implicit
      language: Language
  ): Option[View] =
    for {
      key <- key(page)
      plan <- Mosaics.plan(entries(items, Some(year), None))
    } yield View(
      s"${routes.MosaicsController.year(key, year, None).url}?v=${plan.signature}",
      s"${page.title} $year",
      Some((plan.width, plan.height)),
      lone = plan.images == 1
    )

  /** The mosaic of a whole list, as a link: nothing is read to make it. */
  def link(page: Page, cacheable: Cacheable)(implicit language: Language): Option[View] =
    key(page)
      .filter(_ => entries(cacheable.listItems, None, Some(DefaultMinimum)).size > 1)
      .map(key => View(routes.MosaicsController.list(key, None).url, page.title))
}

/** Serves the mosaics of the lists: see [[util.Mosaics]]. */
class MosaicsController @Inject() (val controllerComponents: ControllerComponents)(implicit
    executionContext: ExecutionContext
) extends BaseController {

  private def items(key: String): Future[Option[Seq[ListItem]]] =
    Sitemap.listKeys
      .collectFirst { case (page, `key`) => page }
      .flatMap(_.fetchables.headOption) match {
      case Some(fetchable) => Cache.get(fetchable).map(cacheable => Some(cacheable.listItems))
      case None            => Future.successful(None)
    }

  private def image(key: String, year: Option[Int], minimum: Option[Double], versioned: Boolean) =
    items(key).flatMap {
      case Some(items) =>
        val entries = ListMosaics.entries(items, year, minimum)

        // A full queue rejects the task, either by throwing or by failing the future
        Try(Future(Mosaics.jpeg(entries))(using Thumbnails.requestContext))
          .fold(Future.failed, identity)
          .map {
            case Some(bytes) =>
              // An address with the signature of the mosaic never shows anything else
              val age = if (versioned) 2592000 else 3600
              Ok(bytes).as("image/jpeg").withHeaders(CACHE_CONTROL -> s"public, max-age=$age")
            case None => NotFound
          }
          .recover { case _: RejectedExecutionException => ServiceUnavailable }
      case None => Future.successful(NotFound)
    }

  /** Every entry of the list. */
  def list(key: String, min: Option[Double]) = Action.async { request =>
    image(
      key,
      None,
      Some(min.getOrElse(ListMosaics.DefaultMinimum)),
      request.getQueryString("v").nonEmpty
    )
  }

  /** The entries of one year: all of them, whatever their rating, unless asked otherwise. */
  def year(key: String, year: Int, min: Option[Double]) = Action.async { request =>
    image(key, Some(year), min, request.getQueryString("v").nonEmpty)
  }
}
