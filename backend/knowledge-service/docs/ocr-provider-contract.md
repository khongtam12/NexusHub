# Internal OCR provider contract

Configure the trusted internal provider with:

```dotenv
OCR_SERVICE_BASE_URL=http://ocr-service:8099
OCR_MIN_CONFIDENCE=0.80
```

Knowledge Service sends `POST {OCR_SERVICE_BASE_URL}/v1/ocr`:

```json
{"imageBase64":"...","contentType":"image/png"}
```

The provider must return:

```json
{"text":"Refunds are available within 30 days","confidence":0.96,"language":"en"}
```

Only a non-empty result at or above `OCR_MIN_CONFIDENCE` becomes `COMPLETED`.
Otherwise the asset becomes `NEEDS_REVIEW`; the text is not exposed to AI
ingestion. A completed OCR result enqueues a normal `PUBLISHED` content event
so ai-service performs its existing versioned reindex.
