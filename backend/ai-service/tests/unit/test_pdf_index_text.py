from app.application.knowledge.ingestion.multimodal import (
    media_references_for_section,
    prepare_pdf_text_for_index,
)


def _image(asset_id: str, page: int) -> dict:
    return {"id": asset_id, "url": f"/api/v1/knowledge/media/{asset_id}", "contentType": "image/png",
            "pageNumber": page}


def test_image_links_are_dropped_but_the_page_text_stays():
    text = (
        "## PDF page 1\n\nIntro paragraph that is long enough to stand on its own as a chunk.\n\n"
        "## PDF page 2\n\nSystem architecture overview with several services.\n\n"
        "![](/api/v1/knowledge/media/arch)"
    )

    prepared = prepare_pdf_text_for_index(text, [_image("arch", 2)])

    assert "![" not in prepared
    assert "/api/v1/knowledge/media" not in prepared
    assert "## PDF page 2\n\nSystem architecture overview with several services." in prepared


def test_title_only_page_folds_into_the_next_page():
    text = (
        "## PDF page 3\n\n1. Project Overview\n\n"
        "## PDF page 4\n\n1.1 Research Problem\n\n![](/api/v1/knowledge/media/p4)\n\n"
        "## PDF page 5\n\nA closing page with enough words to be indexed on its own."
    )

    prepared = prepare_pdf_text_for_index(text, [_image("p4", 4)])

    assert "## PDF page 3" not in prepared
    assert "## PDF page 4\n\n1. Project Overview\n\n1.1 Research Problem" in prepared
    assert "## PDF page 5" in prepared


def test_consecutive_divider_pages_reach_the_first_page_with_content():
    text = (
        "## PDF page 13\n\n4. System Demonstration\n\n"
        "## PDF page 14\n\n5. System Experimentation and Evaluation\n\n"
        "## PDF page 15\n\n5.1 Experimental setup: Docker on a 4-core CPU server with 8 GB RAM."
    )

    prepared = prepare_pdf_text_for_index(text)

    assert prepared.startswith(
        "## PDF page 15\n\n4. System Demonstration\n\n5. System Experimentation and Evaluation\n\n5.1"
    )


def test_short_page_with_an_image_keeps_its_own_page():
    text = "## PDF page 1\n\nShort text one.\n\n## PDF page 2\n\nShort text two."

    prepared = prepare_pdf_text_for_index(text, [_image("one", 1), _image("two", 2)])

    assert prepared == text


def test_last_short_page_is_kept():
    text = "## PDF page 1\n\nA first page with enough real content to be indexed as a chunk on its own.\n\n## PDF page 2\n\nThank you!"

    assert prepare_pdf_text_for_index(text) == text


def test_image_only_page_keeps_its_links():
    text = "## PDF page 1\n\nSome intro text for the first page that is long enough to stand alone as a chunk.\n\n## PDF page 2\n\n![](/m/a)"

    prepared = prepare_pdf_text_for_index(text, [_image("a", 2)])

    assert "## PDF page 2\n\n![](/m/a)" in prepared


def test_non_pdf_sections_are_left_untouched():
    text = (
        "## PDF page 1\n\nTitle\n\n## PDF page 2\n\nBody with real content for the page.\n\n"
        "## Image context\n- Image description: PDF page 2: A diagram"
    )

    prepared = prepare_pdf_text_for_index(text)

    assert prepared.endswith("## Image context\n\n- Image description: PDF page 2: A diagram")
    assert "## PDF page 2\n\nTitle\n\nBody with real content" in prepared


def test_page_media_still_resolves_after_links_are_dropped():
    references = media_references_for_section(["PDF page 4"], [_image("p4", 4), _image("p5", 5)])

    assert [reference.asset_id for reference in references] == ["p4"]
