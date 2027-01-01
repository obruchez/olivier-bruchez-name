package models

/** An image of an item: its cover or poster first, then the others (photos of the stage, the
  * programme...), shown by the viewer.
  *
  * @param path
  *   relative to the images directory, e.g. "plays/Le Horla 2.jpg"
  * @param credit
  *   who took the photo, when it is known
  * @param source
  *   the page the image comes from
  * @param whole
  *   the photo this image shows whole on a blurred background of itself, to fit an upright frame
  */
case class ItemImage(
    path: String,
    credit: Option[String] = None,
    source: Option[String] = None,
    whole: Option[String] = None
)

object ItemImage {

  /** The images of an item as the viewer of the page reads them (JSON): the address of each one, as
    * large as a screen, with its credit and its source.
    */
  def gallery(images: Seq[ItemImage]): String =
    play.api.libs.json.Json.stringify(
      play.api.libs.json.Json.toJson(
        images.map { image =>
          Map("src" -> controllers.routes.CoversController.picture(image.path).url) ++
            image.credit.map("credit" -> _) ++
            image.source.map("source" -> _)
        }
      )
    )
}
