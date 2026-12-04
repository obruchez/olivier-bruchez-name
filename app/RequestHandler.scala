import models.Language
import play.api.Logger
import play.api.http._
import play.api.mvc.{Handler, RequestHeader}
import play.api.routing.Router
import play.core.DefaultWebCommands

import javax.inject.Inject

class RequestHandler @Inject() (
    router: Router,
    errorHandler: HttpErrorHandler,
    configuration: HttpConfiguration,
    filters: HttpFilters
) extends DefaultHttpRequestHandler(
      new DefaultWebCommands,
      None,
      () => router,
      errorHandler,
      configuration,
      filters.filters
    ) {

  /** A page in French has the address of the English page under /fr: the request is routed as the
    * request for that page, and carries the language (see Language.of).
    */
  override def handlerForRequest(request: RequestHeader): (RequestHeader, Handler) = {
    Logger("access").info(s"Request from ${request.remoteAddress}: $request")

    Language.fromPath(request.path) match {
      case Some((language, path)) =>
        super.handlerForRequest(
          request
            .withTarget(request.target.withPath(path))
            .addAttr(Language.Attribute, language)
        )
      case None =>
        super.handlerForRequest(request)
    }
  }
}
