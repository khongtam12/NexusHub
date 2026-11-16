package iuh.fit.contactservice.service;

import iuh.fit.contactservice.dto.request.ImportCommitRequest;
import iuh.fit.contactservice.dto.request.ImportCommitRow;
import iuh.fit.contactservice.dto.response.ImportCommitResult;
import iuh.fit.contactservice.dto.response.ImportPreviewResponse;
import iuh.fit.contactservice.dto.response.ImportRowError;
import iuh.fit.contactservice.dto.response.ImportRowResult;
import iuh.fit.contactservice.model.Company;
import iuh.fit.contactservice.model.Contact;
import iuh.fit.contactservice.model.ContactStatus;
import iuh.fit.contactservice.model.ContactType;
import iuh.fit.contactservice.repository.CompanyRepository;
import iuh.fit.contactservice.repository.ContactRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Import CSV va tao thu công - nguyen tac cot loi: KHONG bao gio tu dong tao
 * 1 contact moi neu email/phone da ton tai trong tenant. Preview khong ghi
 * DB; commit chi cho phep SKIP hoac UPDATE voi dong da phat hien trung -
 * khong co duong nao de "force create" khi trung, phai tu doi du lieu dong do
 * roi import lai neu that su muon 2 ban ghi dung chung email.
 *
 * Cot CSV ho tro: name, email, phone, company (hoac companyName), status, type.
 * status/type chi duoc ap dung khi CREATE (contact hoan toan moi) - UPDATE khong
 * bao gio dong vao 2 field nay, va status=MERGED luon bi tu choi vi day la trang
 * thai noi bo chi duoc set qua ContactService.mergeIntoPrimary.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ContactImportService {
    // Regex don gian, khong tuyet doi RFC 5322 - chi bat cac loi go nham ro rang
    // (thieu @, thieu domain, co khoang trang) ma khong loai bo email hop le hiem gap.
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    // Cho phep dau + o dau (ma vung quoc te) roi 8-15 chu so - bao trum ca so noi
    // dia VN (vd 0901234567) lan dinh dang E.164 (vd +84901234567).
    private static final Pattern PHONE_PATTERN = Pattern.compile("^\\+?[0-9]{8,15}$");

    private final ContactRepository contactRepository;
    private final CompanyRepository companyRepository;

    public ImportPreviewResponse preview(String tenantId, MultipartFile file) {
        List<ImportRowResult> rows = new ArrayList<>();
        // Theo doi email/phone da gap trong CHINH file nay de bat trung lap noi bo -
        // neu khong, 2 dong cung email trong 1 file deu bao "NEW" o preview va chi
        // vo o buoc commit (dong thu 2 bi assertNoConflict tu choi), gay kho hieu.
        java.util.Map<String, Integer> seenEmailRows = new java.util.HashMap<>();
        java.util.Map<String, Integer> seenPhoneRows = new java.util.HashMap<>();
        int rowIndex = 0;
        try (CSVParser parser = CSVFormat.DEFAULT.builder()
                .setHeader().setSkipHeaderRecord(true).setIgnoreHeaderCase(true).setTrim(true)
                .build().parse(utf8ReaderStrippingBom(file.getInputStream()))) {
            for (CSVRecord record : parser) {
                rows.add(evaluateRow(tenantId, rowIndex++, record, seenEmailRows, seenPhoneRows));
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot read the CSV file. Check its format and try again.", e);
        }

        int newCount = (int) rows.stream().filter(r -> "NEW".equals(r.getStatus())).count();
        int dupCount = (int) rows.stream().filter(r -> "DUPLICATE".equals(r.getStatus())).count();
        int dupInFileCount = (int) rows.stream().filter(r -> "DUPLICATE_IN_FILE".equals(r.getStatus())).count();
        int invalidCount = (int) rows.stream().filter(r -> "INVALID".equals(r.getStatus())).count();
        return ImportPreviewResponse.builder().rows(rows)
                .newCount(newCount).duplicateCount(dupCount).duplicateInFileCount(dupInFileCount)
                .invalidCount(invalidCount).build();
    }

    private ImportRowResult evaluateRow(String tenantId, int rowIndex, CSVRecord record,
            java.util.Map<String, Integer> seenEmailRows, java.util.Map<String, Integer> seenPhoneRows) {
        String name = get(record, "name");
        String email = get(record, "email");
        String phone = stripExcelTextPrefix(get(record, "phone"));
        // Chap nhan ca 2 quy uoc ten cot: "company" (file mau tu tao) va "companyName"
        // (dung header ma chinh tinh nang export cua he thong sinh ra) - truoc day chi
        // nhan "company" nen import lai dung file export cua chinh minh bi rot mat company.
        String companyName = get(record, "company");
        if (companyName == null) {
            companyName = get(record, "companyName");
        }
        String contactStatusRaw = get(record, "status");
        String contactTypeRaw = get(record, "type");

        if (email == null && phone == null) {
            return ImportRowResult.builder().rowIndex(rowIndex).name(name).email(null).phone(null)
                    .companyName(companyName).status("INVALID")
                    .errors(List.of("Row must have email or phone")).build();
        }

        List<String> formatErrors = new ArrayList<>();
        if (email != null && !EMAIL_PATTERN.matcher(email).matches()) {
            formatErrors.add("Email không hợp lệ: " + email);
        }
        if (phone != null && !PHONE_PATTERN.matcher(phone).matches()) {
            formatErrors.add("Số điện thoại không hợp lệ: " + phone);
        }
        if (contactStatusRaw != null && !isImportableStatus(contactStatusRaw)) {
            formatErrors.add("Status không hợp lệ (chỉ chấp nhận ACTIVE/ARCHIVED/BLOCKED khi tạo mới): " + contactStatusRaw);
        }
        if (contactTypeRaw != null && !isValidType(contactTypeRaw)) {
            formatErrors.add("Type không hợp lệ (chỉ chấp nhận GUEST/IDENTIFIED): " + contactTypeRaw);
        }
        if (!formatErrors.isEmpty()) {
            return ImportRowResult.builder().rowIndex(rowIndex).name(name).email(email).phone(phone)
                    .companyName(companyName).contactStatus(contactStatusRaw).contactType(contactTypeRaw)
                    .status("INVALID").errors(formatErrors).build();
        }

        ImportRowResult.ImportRowResultBuilder builder = ImportRowResult.builder()
                .rowIndex(rowIndex).name(name).email(email).phone(phone).companyName(companyName)
                .contactStatus(contactStatusRaw).contactType(contactTypeRaw);

        Integer duplicateOfRow = email != null ? seenEmailRows.get(email) : null;
        if (duplicateOfRow == null && phone != null) {
            duplicateOfRow = seenPhoneRows.get(phone);
        }
        if (duplicateOfRow != null) {
            return builder.status("DUPLICATE_IN_FILE").duplicateOfRowIndex(duplicateOfRow).build();
        }
        if (email != null) {
            seenEmailRows.putIfAbsent(email, rowIndex);
        }
        if (phone != null) {
            seenPhoneRows.putIfAbsent(phone, rowIndex);
        }

        Contact matched = null;
        if (email != null) {
            matched = contactRepository.findFirstByTenantIdAndEmail(tenantId, email).orElse(null);
        }
        if (matched == null && phone != null) {
            matched = contactRepository.findFirstByTenantIdAndPhone(tenantId, phone).orElse(null);
        }

        if (matched != null) {
            return builder.status("DUPLICATE")
                    .matchedContactId(matched.getId()).matchedContactName(matched.getName())
                    .matchedContactEmail(matched.getEmail()).matchedContactPhone(matched.getPhone())
                    .matchedContactCompanyName(matched.getCompany() != null ? matched.getCompany().getName() : null)
                    .build();
        }
        return builder.status("NEW").build();
    }

    /**
     * File CSV luu tu Excel (hoac tu chinh tinh nang export cua he thong) thuong
     * co BOM UTF-8 o dau file. Neu khong bo BOM, header dau tien se bi doc thanh
     * "﻿name" thay vi "name" va bi coi la cot khong xac dinh mot cach am tham.
     */
    private Reader utf8ReaderStrippingBom(InputStream inputStream) throws IOException {
        PushbackInputStream pushback = new PushbackInputStream(inputStream, 3);
        byte[] bom = new byte[3];
        int read = pushback.read(bom, 0, 3);
        boolean hasBom = read == 3 && (bom[0] & 0xFF) == 0xEF && (bom[1] & 0xFF) == 0xBB && (bom[2] & 0xFF) == 0xBF;
        if (!hasBom && read > 0) {
            pushback.unread(bom, 0, read);
        }
        return new InputStreamReader(pushback, StandardCharsets.UTF_8);
    }

    /**
     * File export cua chinh he thong (xem ContactService.exportPhoneAsText) ghi dau
     * nhay don o dau gia tri phone de ep Excel hien thi Text thay vi tu doi thanh
     * Number (mat dau + hoac so 0 dau). Boc lai dau nhay nay khi doc lai CSV de
     * round-trip export -> import khong lam sai lech du lieu.
     */
    private String stripExcelTextPrefix(String value) {
        return (value != null && value.startsWith("'")) ? value.substring(1) : value;
    }

    /** MERGED la trang thai noi bo gan voi su kien merge that (reparent channel, publish
     * ContactMergedEvent qua ContactService.mergeIntoPrimary) - khong cho import gan truc
     * tiep vi se tao contact "MERGED" ma khong co merge that su nao xay ra phia sau. */
    private boolean isImportableStatus(String raw) {
        if ("MERGED".equalsIgnoreCase(raw)) {
            return false;
        }
        try {
            ContactStatus.valueOf(raw.toUpperCase(java.util.Locale.ROOT));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private boolean isValidType(String raw) {
        try {
            ContactType.valueOf(raw.toUpperCase(java.util.Locale.ROOT));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private String get(CSVRecord record, String column) {
        if (!record.isMapped(column)) {
            return null;
        }
        String v = record.get(column);
        return (v == null || v.isBlank()) ? null : v.trim();
    }

    @Transactional
    public ImportCommitResult commit(String tenantId, ImportCommitRequest request) {
        int created = 0, updated = 0, skipped = 0, failed = 0;
        List<ImportRowError> errors = new ArrayList<>();

        for (ImportCommitRow row : request.getRows()) {
            try {
                switch (row.getDecision()) {
                    case "SKIP" -> skipped++;
                    case "CREATE" -> {
                        assertNoConflict(tenantId, row);
                        Contact contact = Contact.builder()
                                .tenantId(tenantId).name(row.getName()).email(row.getEmail())
                                .phone(row.getPhone()).type(parseContactType(row.getContactType()))
                                .status(parseContactStatus(row.getContactStatus()))
                                .company(resolveOrCreateCompany(tenantId, row.getCompanyName()))
                                .build();
                        contactRepository.save(contact);
                        created++;
                    }
                    case "UPDATE" -> {
                        if (row.getMatchedContactId() == null) {
                            throw new IllegalArgumentException("UPDATE requires matchedContactId");
                        }
                        Contact existing = contactRepository.findByTenantIdAndId(tenantId, row.getMatchedContactId());
                        if (existing == null) {
                            throw new IllegalArgumentException("Matched contact no longer exists: " + row.getMatchedContactId());
                        }
                        // Chi ghi de field nguoi dung tick chon o buoc preview (diff cu/moi) -
                        // tranh am tham ghi de du lieu ma nguoi dung khong duyet qua.
                        java.util.Set<String> fields = row.getFieldsToUpdate() == null
                                ? java.util.Set.of() : java.util.Set.copyOf(row.getFieldsToUpdate());
                        if (fields.contains("name") && row.getName() != null && !row.getName().isBlank()) {
                            existing.setName(row.getName());
                        }
                        if (fields.contains("phone") && row.getPhone() != null && !row.getPhone().isBlank()) {
                            existing.setPhone(row.getPhone());
                        }
                        if (fields.contains("companyName") && row.getCompanyName() != null && !row.getCompanyName().isBlank()) {
                            existing.setCompany(resolveOrCreateCompany(tenantId, row.getCompanyName()));
                        }
                        contactRepository.save(existing);
                        updated++;
                    }
                    default -> throw new IllegalArgumentException("Invalid decision: " + row.getDecision());
                }
            } catch (Exception e) {
                failed++;
                String publicMessage = e instanceof IllegalArgumentException && e.getMessage() != null
                        ? e.getMessage()
                        : "This row could not be saved.";
                if (!(e instanceof IllegalArgumentException)) {
                    log.error("Contact import row failed tenantId={} rowIndex={}", tenantId, row.getRowIndex(), e);
                }
                errors.add(ImportRowError.builder().rowIndex(row.getRowIndex()).message(publicMessage).build());
            }
        }
        return ImportCommitResult.builder().created(created).updated(updated)
                .skipped(skipped).failed(failed).errors(errors).build();
    }

    /** Mac dinh ACTIVE neu CSV khong co cot status; tu choi MERGED va gia tri khong hop le -
     * khong tin tuyet doi preview, payload commit co the bi chinh sua thu cong truoc khi gui. */
    private ContactStatus parseContactStatus(String raw) {
        if (raw == null || raw.isBlank()) {
            return ContactStatus.ACTIVE;
        }
        if (!isImportableStatus(raw)) {
            throw new IllegalArgumentException("Invalid or disallowed status for import: " + raw);
        }
        return ContactStatus.valueOf(raw.toUpperCase(java.util.Locale.ROOT));
    }

    private ContactType parseContactType(String raw) {
        if (raw == null || raw.isBlank()) {
            return ContactType.IDENTIFIED;
        }
        if (!isValidType(raw)) {
            throw new IllegalArgumentException("Invalid type for import: " + raw);
        }
        return ContactType.valueOf(raw.toUpperCase(java.util.Locale.ROOT));
    }

    /** Tu choi CREATE neu email/phone da ton tai o thoi diem commit - khong tin tuyet doi preview. */
    private void assertNoConflict(String tenantId, ImportCommitRow row) {
        if (row.getEmail() != null && !row.getEmail().isBlank()
                && contactRepository.findFirstByTenantIdAndEmail(tenantId, row.getEmail()).isPresent()) {
            throw new IllegalStateException("Email already exists, choose SKIP or UPDATE instead: " + row.getEmail());
        }
        if (row.getPhone() != null && !row.getPhone().isBlank()
                && contactRepository.findFirstByTenantIdAndPhone(tenantId, row.getPhone()).isPresent()) {
            throw new IllegalStateException("Phone already exists, choose SKIP or UPDATE instead: " + row.getPhone());
        }
    }

    /** So khop khong phan biet hoa/thuong (ten da duoc trim o get()) de tranh tao trung
     * "Acme Corp" / "acme corp" thanh 2 company rieng biet qua nhieu lan import. */
    private Company resolveOrCreateCompany(String tenantId, String companyName) {
        if (companyName == null || companyName.isBlank()) {
            return null;
        }
        return companyRepository.findByTenantIdAndNameIgnoreCase(tenantId, companyName)
                .orElseGet(() -> companyRepository.save(
                        Company.builder().tenantId(tenantId).name(companyName).build()));
    }
}
