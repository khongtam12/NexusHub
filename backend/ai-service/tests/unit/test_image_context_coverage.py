from app.application.knowledge.ingestion.multimodal import image_context_from_content


def test_different_images_can_share_the_same_description():
    context = image_context_from_content(
        "![Áo sơ mi](product1.png)\n"
        "![Áo sơ mi](product2.png)\n"
        "![Áo khoác](product3.png)"
    )
    assert context.image_count == 3
    assert context.missing_text_count == 0
    assert context.text.count("Áo sơ mi") == 1


def test_multiple_descriptions_do_not_cover_another_image():
    context = image_context_from_content(
        '<img src="product1.png" alt="Shirt"><img src="product2.png">',
        [
            {"id": "first", "url": "product1.png", "caption": "Blue", "ocrText": "Size M"},
            {"id": "second", "url": "product2.png"},
        ],
    )
    assert context.image_count == 2
    assert context.missing_text_count == 1
    assert all(text in context.text for text in ("Shirt", "Blue", "Size M"))


def test_id_and_url_join_repeated_references_to_the_same_asset():
    context = image_context_from_content(
        '<img src="image.png" alt=" ">\n![](image.png)\n![](alternate.png)',
        iter([
            {"id": "first", "url": "image.png", "ocrText": "A diagram", "pageNumber": 5},
            {"assetId": "first", "url": "alternate.png"},
            {"contentType": "application/pdf", "url": "article.pdf"},
        ]),
    )
    assert context.image_count == 1
    assert context.missing_text_count == 0
    assert context.text.endswith("PDF page 5: A diagram")


def test_images_without_a_url_or_id_are_counted_separately():
    context = image_context_from_content('<img title="Diagram"><img>')
    assert context.image_count == 2
    assert context.missing_text_count == 1
