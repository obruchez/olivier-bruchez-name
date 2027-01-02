package controllers

import play.api.mvc._
import util.Thumbnails

import java.util.concurrent.RejectedExecutionException
import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import scala.util.Try

/** Serves small JPEG versions of the covers and posters stored (full size) with the data: see
  * [[util.Thumbnails]].
  */
class CoversController @Inject() (val controllerComponents: ControllerComponents)(implicit
    executionContext: ExecutionContext
) extends BaseController {

  def cover(encodedPath: String) = image(encodedPath, Thumbnails.Covers, signed = true)

  def blogImage(encodedPath: String) = image(encodedPath, Thumbnails.BlogImages, signed = false)

  /** The same image as a cover, as large as a screen: what the viewer shows. */
  def picture(encodedPath: String) = image(encodedPath, Thumbnails.Pictures, signed = true)

  /** @param signed
    *   the pages give the address of these images with the signature of their original ("v"): see
    *   [[CoversController.coverUrl]]
    */
  private def image(encodedPath: String, kind: Thumbnails.Kind, signed: Boolean) = Action.async {
    request =>
      // The rest-of-path parameter comes as it is in the URL ("Le%20Horla.jpg")
      val path = java.net.URLDecoder.decode(encodedPath.replace("+", "%2B"), "UTF-8")
      val key = Thumbnails.key(kind, path)

      // The patterns allow no "/" in the file name, so the path cannot leave its directory, and names
      // such as "Monsters, Inc..jpg" are fine
      if (!kind.validPath.matches(path))
        Future.successful(NotFound)
      else {
        // Kept for a month by the browser only at an address that never shows anything else: the one
        // with the signature of the original this very thumbnail was made from. Asked after the
        // thumbnail is there: only then is its original known.
        def lasting: Boolean =
          !signed || request.getQueryString("v").exists(Thumbnails.madeFrom(key, kind, _))

        Thumbnails.cached(key, kind) match {
          case Some(bytes) =>
            Future.successful(result(Some(bytes), lasting))
          case None =>
            // A full queue rejects the task, either by throwing or by failing the future
            Try(Future(Thumbnails.get(key, kind))(using Thumbnails.requestContext))
              .fold(Future.failed, identity)
              .map(result(_, lasting))
              .recover { case _: RejectedExecutionException => ServiceUnavailable }
        }
      }
  }

  private def result(thumbnail: Option[Array[Byte]], lasting: => Boolean): Result =
    thumbnail match {
      case Some(bytes) =>
        val age = if (lasting) 2592000 else 3600
        Ok(bytes).as("image/jpeg").withHeaders(CACHE_CONTROL -> s"public, max-age=$age")
      case None =>
        NotFound
    }
}

object CoversController {

  /** The address of the small version of a cover, with the signature of its original when it is
    * known: a replaced image, even under the same file name, gets a new address, so no browser goes
    * on showing the old one.
    */
  def coverUrl(path: String): String =
    withSignature(routes.CoversController.cover(path).url, path)

  /** The address of the same image, as large as a screen. */
  def pictureUrl(path: String): String =
    withSignature(routes.CoversController.picture(path).url, path)

  private def withSignature(url: String, path: String): String =
    url + Thumbnails.signature(Thumbnails.Covers, path).fold("")("?v=" + _)
}
