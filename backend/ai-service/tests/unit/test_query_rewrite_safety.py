import pytest

from app.domain.pipeline.query_rewrite import build_retrieval_queries


@pytest.mark.parametrize("identifier", [
    "ORD-20261118-8A20C14CAD", "agent@example.com",
    "3b204759-6dbc-4045-8788-758eb05b4c03", "SKU123456",
])
def test_long_query_rewrites_without_changing_identifiers(identifier):
    query = f"Tôi muốn hoan tien đơn hàng {identifier} vào ngày 18/11"
    result = build_retrieval_queries(query, 5)
    assert result[0] == query
    assert len(result) == 2
    assert identifier in result[1]
    assert "hoàn tiền" in result[1]
    assert "18/11" in result[1]


def test_disabled_and_no_match_return_only_original():
    assert build_retrieval_queries("hoan tien", 0) == ["hoan tien"]
    assert build_retrieval_queries("Không hoàn tiền", 5) == ["Không hoàn tiền"]
