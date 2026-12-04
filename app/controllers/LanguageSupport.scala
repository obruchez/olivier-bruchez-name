package controllers

import models.Language
import play.api.mvc.RequestHeader

/** For controllers: the language of the page being served is the one of the request's address. */
trait LanguageSupport {
  implicit def languageOfRequest(implicit request: RequestHeader): Language = Language.of(request)
}
