# Knowledge image ingestion contract

The AI service does not download files or run OCR during a content-sync event.
The knowledge service must extract text from an uploaded image asynchronously,
then include the completed metadata when it sends or exposes a `PUBLISHED`
content record.

```json
{
  "body": "<p>How to read the invoice</p><img src=\"...\" alt=\"Invoice total example\">",
  "attachments": [
    {
      "fileName": "invoice-example.jpg",
      "contentType": "image/jpeg",
      "altText": "Invoice showing where the total appears",
      "caption": "Example invoice",
      "ocrText": "Total due: 490,000 VND"
    }
  ]
}
```

`altText`, `caption`, `ocrText`, and `extractedText` are appended to the
searchable document as an **Image context** section. The source image URL is
never fetched by ai-service. An image that has no usable text remains indexable
but produces the `IMAGE_TEXT_UNAVAILABLE` quality flag, so the Fin AI Agent UI
can ask the owner to add a caption or wait for OCR.

For a future OCR worker, store the OCR result in the attachment metadata,
increment the content version, and emit the existing `PUBLISHED` sync event.
That reuses the versioned ingestion flow and prevents partially extracted text
from becoming active.
