# Adding a New Country Policy Pack

The system decouples all country-specific admission, attestation, APS, grading, and visa rules into declarative YAML under `configs/countries/`.

1. Copy `configs/countries/TEMPLATE.yaml` to `configs/countries/<ISO2>.yaml` (e.g., `IN.yaml` or `BD.yaml`).
2. Populate:
   - `aps_certificate.required` (e.g., `true` for India/China/Vietnam/Mongolia; `false` for Bangladesh/Nigeria/Pakistan).
   - `legalization_and_attestation.hague_apostille_valid_in_germany` and local verification authorities.
   - `visa_missions.jurisdictions` (mission names, provinces, estimated queue ranges).
   - `education_routes` and `grading_scales`.
3. Ingest that country's Anabin institutions/degrees and select the new country in **Menu (☰)** or `/v1/tuning`. Zero Python application code changes are required.
