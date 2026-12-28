package controllers

import actors.Master
import models.subscriptions.Subscriptions
import models.{Label, Language, Page}
import play.api.mvc._

import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future, blocking}

/** The blog by e-mail: asking for it, confirming, ending it. See Subscriptions. */
class SubscriptionsController @Inject() (val controllerComponents: ControllerComponents)
    extends BaseController
    with LanguageSupport {
  import SubscriptionsController._

  // Files and mail servers are slow: off the threads that serve the pages
  private given ExecutionContext = Master.system.dispatcher

  private def enabled(block: => Future[Result])(implicit request: RequestHeader): Future[Result] =
    if (Subscriptions.enabled) block
    else Future.successful(NotFound(views.html.notFound(request.path)))

  private def message(keys: String*)(implicit language: Language): play.twirl.api.Html =
    views.html.subscription(page, keys)

  /** The form: an address. Whatever happens to it, the answer is the same page. */
  def subscribe = Action.async(parse.formUrlEncoded) { implicit request =>
    enabled {
      def field(name: String): String =
        request.body.get(name).flatMap(_.headOption).getOrElse("").trim

      val email = field("email")
      val language = Language.of(request)

      if (field(Trap).nonEmpty)
        // A field that people do not see was filled in: a robot, which gets the usual answer
        Future.successful(SeeOther(language.url(routes.SubscriptionsController.requested)))
      else if (!Subscriptions.validEmail(email.toLowerCase))
        Future.successful(BadRequest(message("subscription.invalid")))
      else
        Future(blocking(Subscriptions.request(email, language, visitor(request))))
          .map(_ => SeeOther(language.url(routes.SubscriptionsController.requested)))
    }
  }

  def requested = Action.async { implicit request =>
    enabled(Future.successful(Ok(message("subscription.sent", "subscription.sent.spam"))))
  }

  def confirm(token: String) = Action.async { implicit request =>
    enabled {
      Future(blocking(Subscriptions.confirm(token))).map {
        case true  => Ok(message("subscription.confirmed"))
        case false => NotFound(message("subscription.unknown"))
      }
    }
  }

  /** The link of a message: asks before doing anything, since mail programs follow links on their
    * own.
    */
  def unsubscribeForm(token: String) = Action.async { implicit request =>
    enabled {
      Future(blocking(Subscriptions.subscriber(token))).map {
        case Some(subscriber) => Ok(views.html.unsubscribe(page, subscriber.email, token))
        case None             => NotFound(message("subscription.unknown"))
      }
    }
  }

  /** The button of that page, or the one of a mail program (which sends the token in the address).
    */
  def unsubscribe = Action.async(parse.formUrlEncoded) { implicit request =>
    enabled {
      val token = request
        .getQueryString("token")
        .orElse(request.body.get("token").flatMap(_.headOption))
        .getOrElse("")

      Future(blocking(Subscriptions.unsubscribe(token))).map {
        case true  => Ok(message("subscription.unsubscribed"))
        case false => NotFound(message("subscription.unknown"))
      }
    }
  }
}

object SubscriptionsController {
  // The name of a field of the form that people do not see
  val Trap = "website"

  // Under /blog: "Blog" stays selected in the menu
  private val page = Page(Label.Key("page.subscription"), "/blog/subscribe")

  /** Where the request came from. The site sits behind a proxy, which adds the address of the
    * visitor at the end of X-Forwarded-For.
    */
  private def visitor(request: RequestHeader): String =
    request.headers
      .get("X-Forwarded-For")
      .flatMap(_.split(",").map(_.trim).filter(_.nonEmpty).lastOption)
      .getOrElse(request.remoteAddress)
}
