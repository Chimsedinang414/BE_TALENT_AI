import { Controller, Get, Header, NotFoundException, Param, StreamableFile } from "@nestjs/common";
import { createReadStream } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join } from "node:path";

const require = createRequire(import.meta.url);
const assetsDirectory = dirname(require.resolve("swagger-ui-dist/package.json"));
const assetTypes: Record<string, string> = {
    "swagger-ui.css": "text/css",
    "swagger-ui-bundle.js": "application/javascript",
    "swagger-ui-standalone-preset.js": "application/javascript",
};

@Controller("docs")
export class SwaggerUiController {
    @Get()
    @Header("Content-Type", "text/html; charset=utf-8")
    index() {
        return `<!doctype html>
<html lang="vi"><head><meta charset="utf-8"><title>AI Matching API</title>
<link rel="stylesheet" href="/docs/assets/swagger-ui.css"></head>
<body><div id="swagger-ui"></div>
<script src="/docs/assets/swagger-ui-bundle.js"></script>
<script src="/docs/assets/swagger-ui-standalone-preset.js"></script>
<script>
window.onload = function () {
  SwaggerUIBundle({
    url: '/v3/api-docs',
    dom_id: '#swagger-ui',
    deepLinking: true,
    presets: [SwaggerUIBundle.presets.apis, SwaggerUIStandalonePreset],
    layout: 'StandaloneLayout'
  });
};
</script></body></html>`;
    }

    @Get("assets/:fileName")
    asset(@Param("fileName") fileName: string) {
        const type = assetTypes[fileName];
        if (!type) throw new NotFoundException();
        return new StreamableFile(createReadStream(join(assetsDirectory, fileName)), { type });
    }
}
