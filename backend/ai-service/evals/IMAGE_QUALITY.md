# Image attachment quality gate

Copy `golden_image_questions.example.jsonl` to a tenant-owned file, replace
the placeholder tenant and asset IDs only after a reviewer has approved the
correct image for each question, then run:

```powershell
python scripts/evaluate_image_attachments.py `
  --golden-file evals/golden_image_questions.<tenant>.jsonl `
  --tenant-id <tenant-id>
```

`ATTACH` cases require the exact approved asset IDs. `NO_ATTACH` cases are as
important: they ensure the agent withholds images when evidence is uncertain.

The default release gate requires at least 0.95 precision and abstention rate,
and allows at most 0.05 wrong-image rate. The runner evaluates retrieval image
candidates; unit tests separately enforce that only cited chunks can expose an
image in a customer-facing answer.
