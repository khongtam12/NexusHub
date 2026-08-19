import type { ColumnOption } from "@/components/crm/column-picker";

/**
 * Field cung, luon co that trong ContactResponse/CompanyResponse - khac voi
 * custom attribute (dong, tuy tenant). Chi liet ke field co y nghia hien thi
 * dang bang - loai avatarUrl (da la anh dai dien canh Name), id/tenantId
 * (dinh danh noi bo), notes (danh sach text tu do, xem trong detail panel).
 */
export const CONTACT_BASE_COLUMNS: ColumnOption[] = [
  { key: "email", label: "Email" },
  { key: "phone", label: "Phone" },
  { key: "company", label: "Company" },
  { key: "type", label: "Type" },
  { key: "status", label: "Status" },
  { key: "tags", label: "Tags" },
  { key: "channels", label: "Channels" },
  { key: "emailSubscribed", label: "Email subscribed" },
  { key: "lastActivityAt", label: "Last activity" },
  { key: "createdAt", label: "Created" },
];

/**
 * Giong CONTACT_BASE_COLUMNS - chi lay field that, co y nghia tren Company.
 * Cac thuoc tinh kieu Intercom nhu "Company web sessions"/"Plan"/"Monthly
 * spend"/"Company segment" KHONG co trong domain nay (khong phai CRM
 * billing/analytics) nen khong bia cot cho no. "industry"/"size" la field
 * that tren Company entity (nhap tay qua form), khac voi custom attribute
 * (dong, tuy tenant tu dinh nghia).
 */
export const COMPANY_BASE_COLUMNS: ColumnOption[] = [
  { key: "website", label: "Website" },
  { key: "industry", label: "Company industry" },
  { key: "size", label: "Company size" },
  { key: "createdAt", label: "Created" },
  { key: "tags", label: "Tags" },
  { key: "contactCount", label: "People" },
];

/**
 * Mac dinh chi hien nhung cot da co tu truoc (yeu cau: "mac dinh van la cac
 * thong tin hien tai") - cot moi them vao CONTACT_BASE_COLUMNS/COMPANY_BASE_COLUMNS
 * phai tu bat qua ColumnPicker, khong tu dong hien.
 */
export const DEFAULT_CONTACT_VISIBLE_COLUMNS = ["email", "phone", "company", "type", "status"];
export const DEFAULT_COMPANY_VISIBLE_COLUMNS = ["website", "createdAt"];
