import { Controller, Get } from "@nestjs/common";
import { previewOpenApiDocument } from "./preview-openapi.document.js";

@Controller("v3/api-docs")
export class PreviewOpenApiController {
    @Get()
    getDocument() {
        return previewOpenApiDocument;
    }
}
