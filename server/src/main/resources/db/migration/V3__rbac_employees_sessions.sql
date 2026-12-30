-- Version 3: username login, employee records, RBAC catalog and login throttling.
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS username varchar(80);
ALTER TABLE app_users ADD COLUMN IF NOT EXISTS phone varchar(40);
CREATE UNIQUE INDEX IF NOT EXISTS uq_app_users_username_ci
 ON app_users(lower(username)) WHERE username IS NOT NULL AND length(trim(username))>0;

CREATE TABLE IF NOT EXISTS employees (
 user_id uuid PRIMARY KEY REFERENCES app_users(id) ON DELETE RESTRICT,
 employee_code varchar(60) NOT NULL UNIQUE,
 phone varchar(40),
 job_title varchar(120),
 hired_at date NOT NULL DEFAULT current_date,
 created_by uuid REFERENCES app_users(id),
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_employees_phone
 ON employees(phone) WHERE phone IS NOT NULL AND length(trim(phone))>0;

CREATE TABLE IF NOT EXISTS auth_login_attempts (
 identifier_hash char(64) PRIMARY KEY,
 failed_attempts integer NOT NULL DEFAULT 0,
 window_started_at timestamptz NOT NULL DEFAULT now(),
 locked_until timestamptz,
 updated_at timestamptz NOT NULL DEFAULT now()
);

INSERT INTO permissions(code,name_ar) VALUES
 ('dashboard.read','عرض لوحة المتجر'),
 ('products.read','عرض المنتجات'),
 ('products.manage','إدارة المنتجات'),
 ('categories.manage','إدارة الأقسام'),
 ('inventory.read','عرض المخزون'),
 ('inventory.adjust','تسوية المخزون'),
 ('sales.read','عرض المبيعات'),
 ('sales.create','إنشاء المبيعات'),
 ('purchases.read','عرض المشتريات'),
 ('purchases.receive','استلام المشتريات'),
 ('suppliers.read','عرض الموردين'),
 ('suppliers.manage','إدارة الموردين'),
 ('customers.read','عرض العملاء'),
 ('customers.manage','إدارة العملاء'),
 ('payments.review','مراجعة المدفوعات'),
 ('accounting.read','عرض المحاسبة'),
 ('accounting.manage','إدارة المحاسبة'),
 ('employees.manage','إدارة الموظفين'),
 ('roles.manage','إدارة الأدوار والصلاحيات'),
 ('reports.read','عرض التقارير'),
 ('settings.manage','إعدادات المتجر'),
 ('audit.read','عرض سجل العمليات'),
 ('backup.manage','إدارة النسخ الاحتياطية'),
 ('storefront.browse','تصفح واجهة العميل'),
 ('storefront.checkout','إتمام الطلبات')
ON CONFLICT(code) DO NOTHING;

INSERT INTO role_permissions(role_code,permission_code)
SELECT 'SUPER_ADMIN',code FROM permissions
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions(role_code,permission_code) VALUES
 ('ADMIN','dashboard.read'),('ADMIN','products.read'),('ADMIN','products.manage'),
 ('ADMIN','categories.manage'),('ADMIN','inventory.read'),('ADMIN','inventory.adjust'),
 ('ADMIN','sales.read'),('ADMIN','sales.create'),('ADMIN','purchases.read'),
 ('ADMIN','purchases.receive'),('ADMIN','suppliers.read'),('ADMIN','suppliers.manage'),
 ('ADMIN','customers.read'),('ADMIN','customers.manage'),('ADMIN','payments.review'),
 ('ADMIN','accounting.read'),('ADMIN','accounting.manage'),('ADMIN','employees.manage'),
 ('ADMIN','reports.read'),('ADMIN','settings.manage'),('ADMIN','audit.read'),
 ('SALES','dashboard.read'),('SALES','products.read'),('SALES','sales.read'),
 ('SALES','sales.create'),('SALES','customers.read'),('SALES','customers.manage'),
 ('SALES','storefront.browse'),
 ('WAREHOUSE','dashboard.read'),('WAREHOUSE','products.read'),('WAREHOUSE','products.manage'),
 ('WAREHOUSE','categories.manage'),('WAREHOUSE','inventory.read'),('WAREHOUSE','inventory.adjust'),
 ('WAREHOUSE','purchases.read'),('WAREHOUSE','purchases.receive'),('WAREHOUSE','suppliers.read'),
 ('WAREHOUSE','suppliers.manage'),('WAREHOUSE','reports.read'),
 ('ACCOUNTANT','dashboard.read'),('ACCOUNTANT','sales.read'),('ACCOUNTANT','purchases.read'),
 ('ACCOUNTANT','suppliers.read'),('ACCOUNTANT','customers.read'),('ACCOUNTANT','payments.review'),
 ('ACCOUNTANT','accounting.read'),('ACCOUNTANT','accounting.manage'),('ACCOUNTANT','reports.read'),
 ('CUSTOMER','storefront.browse'),('CUSTOMER','storefront.checkout')
ON CONFLICT DO NOTHING;

CREATE INDEX IF NOT EXISTS idx_user_sessions_user_active
 ON user_sessions(user_id,expires_at) WHERE revoked_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_employees_code ON employees(employee_code);
