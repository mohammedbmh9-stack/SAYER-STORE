import { createClient } from "npm:@supabase/supabase-js@2.51.0";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json; charset=utf-8",
};

function reply(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: corsHeaders });
}

function getSecret(): string | undefined {
  const direct = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (direct) return direct;
  const raw = Deno.env.get("SUPABASE_SECRET_KEYS");
  if (!raw) return undefined;
  try {
    const values = JSON.parse(raw) as Record<string, string>;
    return values.default ?? Object.values(values)[0];
  } catch {
    return undefined;
  }
}

function isObject(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isUuid(value: unknown): value is string {
  return typeof value === "string"
    && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

function isMoney(value: unknown): value is number {
  return typeof value === "number" && Number.isFinite(value) && value >= 0;
}

const paymentMethods = new Set(["cash", "bank_transfer", "card", "other"]);

Deno.serve(async (request: Request) => {
  if (request.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (request.method !== "POST") return reply(405, { error: "method_not_allowed" });

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceKey = getSecret();
  const publicKey = Deno.env.get("SUPABASE_PUBLISHABLE_KEY")
    ?? Deno.env.get("SUPABASE_ANON_KEY");
  if (!supabaseUrl || !serviceKey || !publicKey) {
    return reply(500, { error: "server_configuration_missing" });
  }

  const authorization = request.headers.get("Authorization") ?? "";
  const token = authorization.replace(/^Bearer\s+/i, "");
  if (!token) return reply(401, { error: "authentication_required" });

  const userClient = createClient(supabaseUrl, publicKey, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: "Bearer " + token } },
  });
  const admin = createClient(supabaseUrl, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: authResult, error: authError } = await userClient.auth.getUser(token);
  if (authError || !authResult.user) return reply(401, { error: "invalid_session" });
  const actorId = authResult.user.id;

  const { data: profile, error: profileError } = await admin
    .from("profiles")
    .select("id, role_code, is_active")
    .eq("id", actorId)
    .maybeSingle();

  if (profileError || !profile?.is_active) {
    return reply(403, { error: "active_employee_required" });
  }

  const rawBody = await request.text();
  if (rawBody.length > 256_000) return reply(413, { error: "request_too_large" });

  let body: Record<string, unknown>;
  try {
    const parsed: unknown = JSON.parse(rawBody);
    if (!isObject(parsed)) return reply(400, { error: "invalid_request_body" });
    body = parsed;
  } catch {
    return reply(400, { error: "invalid_json" });
  }

  const action = body.action;

  // Read-only employee catalog endpoint. Customers and guests must use public_catalog.
  if (action === "list_products") {
    const staffRoles = ["owner", "manager", "accountant", "warehouse_keeper", "salesperson"];
    if (!staffRoles.includes(profile.role_code)) {
      return reply(403, { error: "employee_catalog_forbidden" });
    }
    // Sales staff need selling details, but must never receive purchase cost.
    // This mirrors the app's seesCost(role) rule and keeps privileged fields out
    // of the HTTP response rather than merely hiding them in the UI.
    const canSeeCost = ["owner", "manager", "accountant", "warehouse_keeper"]
      .includes(profile.role_code);
    const productColumns = canSeeCost
      ? "id, sku, barcode, name, description, category_id, unit_name, cost_price, sale_price, min_stock, track_stock, is_active"
      : "id, sku, barcode, name, description, category_id, unit_name, sale_price, min_stock, track_stock, is_active";
    const { data, error } = await admin
      .from("products")
      .select(productColumns)
      .order("name", { ascending: true });
    if (error) {
      console.error("staff catalog read failed", error.code, error.message);
      return reply(500, { error: "catalog_unavailable" });
    }
    return reply(200, data ?? []);
  }

  const idempotencyKey = body.idempotency_key;
  if (typeof idempotencyKey !== "string" || idempotencyKey.length < 16 || idempotencyKey.length > 120) {
    return reply(400, { error: "valid_idempotency_key_required" });
  }

  let rpcName: string;
  let rpcArgs: Record<string, unknown>;
  let allowedRoles: string[];

  if (action === "create_sale") {
    allowedRoles = ["owner", "manager", "salesperson"];
    if (!isUuid(body.warehouse_id) || !Array.isArray(body.items) || body.items.length < 1 || body.items.length > 300) {
      return reply(400, { error: "invalid_sale_request" });
    }
    if (body.customer_id !== undefined && body.customer_id !== null && !isUuid(body.customer_id)) {
      return reply(400, { error: "invalid_customer_id" });
    }
    const discount = body.discount_amount ?? 0;
    const tax = body.tax_amount ?? 0;
    const paid = body.paid_amount ?? 0;
    if (!isMoney(discount) || !isMoney(tax) || !isMoney(paid)) {
      return reply(400, { error: "invalid_sale_amounts" });
    }
    const itemsValid = body.items.every((item: unknown) => isObject(item)
      && isUuid(item.product_id)
      && typeof item.quantity === "number" && Number.isFinite(item.quantity) && item.quantity > 0
      && typeof item.unit_price === "number" && Number.isFinite(item.unit_price) && item.unit_price >= 0
      && (item.discount_amount === undefined
        || (typeof item.discount_amount === "number" && Number.isFinite(item.discount_amount) && item.discount_amount >= 0)));
    if (!itemsValid) return reply(400, { error: "invalid_sale_items" });
    const method = body.payment_method ?? null;
    if (paid > 0 && (typeof method !== "string" || !paymentMethods.has(method))) {
      return reply(400, { error: "invalid_payment_method" });
    }
    rpcName = "create_sale_transaction";
    rpcArgs = {
      p_actor_id: actorId,
      p_idempotency_key: idempotencyKey,
      p_warehouse_id: body.warehouse_id,
      p_items: body.items,
      p_customer_id: body.customer_id ?? null,
      p_discount: discount,
      p_tax: tax,
      p_paid: paid,
      p_payment_method: method,
      p_notes: typeof body.notes === "string" ? body.notes.slice(0, 2000) : null,
    };
  } else if (action === "adjust_inventory") {
    allowedRoles = ["owner", "manager", "warehouse_keeper"];
    if (!isUuid(body.warehouse_id) || !isUuid(body.product_id)
      || typeof body.quantity_delta !== "number" || !Number.isFinite(body.quantity_delta)
      || body.quantity_delta === 0
      || typeof body.notes !== "string" || body.notes.trim().length < 3) {
      return reply(400, { error: "invalid_inventory_adjustment" });
    }
    rpcName = "adjust_inventory_transaction";
    rpcArgs = {
      p_actor_id: actorId,
      p_idempotency_key: idempotencyKey,
      p_warehouse_id: body.warehouse_id,
      p_product_id: body.product_id,
      p_quantity_delta: body.quantity_delta,
      p_notes: body.notes.trim().slice(0, 2000),
    };
  } else if (action === "receive_purchase") {
    allowedRoles = ["owner", "manager", "accountant", "warehouse_keeper"];
    if (!isUuid(body.supplier_id) || !isUuid(body.warehouse_id)
      || !Array.isArray(body.items) || body.items.length < 1 || body.items.length > 300) {
      return reply(400, { error: "invalid_purchase_request" });
    }
    const discount = body.discount_amount ?? 0;
    const tax = body.tax_amount ?? 0;
    const paid = body.paid_amount ?? 0;
    if (!isMoney(discount) || !isMoney(tax) || !isMoney(paid)) {
      return reply(400, { error: "invalid_purchase_amounts" });
    }
    const itemsValid = body.items.every((item: unknown) => isObject(item)
      && isUuid(item.product_id)
      && typeof item.quantity === "number" && Number.isFinite(item.quantity) && item.quantity > 0
      && typeof item.unit_cost === "number" && Number.isFinite(item.unit_cost) && item.unit_cost >= 0
      && (item.discount_amount === undefined
        || (typeof item.discount_amount === "number" && Number.isFinite(item.discount_amount) && item.discount_amount >= 0)));
    if (!itemsValid) return reply(400, { error: "invalid_purchase_items" });
    const method = body.payment_method ?? null;
    if (paid > 0 && (typeof method !== "string" || !paymentMethods.has(method))) {
      return reply(400, { error: "invalid_payment_method" });
    }
    rpcName = "receive_purchase_transaction";
    rpcArgs = {
      p_actor_id: actorId,
      p_idempotency_key: idempotencyKey,
      p_supplier_id: body.supplier_id,
      p_warehouse_id: body.warehouse_id,
      p_items: body.items,
      p_discount: discount,
      p_tax: tax,
      p_paid: paid,
      p_payment_method: method,
      p_notes: typeof body.notes === "string" ? body.notes.slice(0, 2000) : null,
    };
  } else if (action === "create_expense") {
    allowedRoles = ["owner", "manager", "accountant"];
    if (!isUuid(body.expense_account_id) || !isUuid(body.cash_account_id)
      || typeof body.amount !== "number" || !Number.isFinite(body.amount) || body.amount <= 0
      || typeof body.description !== "string" || body.description.trim().length < 3
      || typeof body.expense_date !== "string"
      || !/^\d{4}-\d{2}-\d{2}$/.test(body.expense_date)
      || !["cash", "bank_transfer"].includes(String(body.payment_method))) {
      return reply(400, { error: "invalid_expense_request" });
    }
    rpcName = "create_expense_transaction";
    rpcArgs = {
      p_actor_id: actorId,
      p_idempotency_key: idempotencyKey,
      p_expense_account_id: body.expense_account_id,
      p_cash_account_id: body.cash_account_id,
      p_amount: body.amount,
      p_description: body.description.trim().slice(0, 2000),
      p_expense_date: body.expense_date,
      p_payment_method: body.payment_method,
    };
  } else {
    return reply(400, { error: "unsupported_action" });
  }

  if (!allowedRoles.includes(profile.role_code)) {
    return reply(403, { error: "operation_forbidden_for_role" });
  }

  const { data, error } = await admin.rpc(rpcName, rpcArgs);
  if (error) {
    console.error("store operation failed", action, error.code, error.message);
    return reply(400, { error: "operation_rejected", code: error.code ?? "unknown" });
  }
  return reply(200, data && isObject(data) ? data : { ok: true, result: data });
});
