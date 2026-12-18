# Updating for Upcoming Intake Cycles (e.g., SoSe 2028, WiSe 2028/29)

1. Duplicate `configs/intakes/WiSe_2027_28.yaml` to `configs/intakes/<NEW_CYCLE>.yaml` (e.g., `SoSe_2028.yaml` or `WiSe_2028_29.yaml`).
2. Update:
   - `lecture_start_approx`, `semester_start_date`, `semester_end_date`.
   - `deadlines` (`statutory_standard_intl_deadline`, early windows).
   - `uni_assist` fees, `blocked_account` statutory BAföG threshold, and `tuition_policies`.
3. Run `.venv/bin/uni-rag ingest --source all` to detect content hash deltas via atomic checkpoints and update `ProgramIntakeOffering` rows without overwriting historical intakes.
