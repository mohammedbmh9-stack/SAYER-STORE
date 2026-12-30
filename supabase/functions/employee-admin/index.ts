import { createClient } from "npm:@supabase/supabase-js@2.51.0";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Content-Type": "application/json; charset=utf-8",
};

function response(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), { status, headers: corsHeaders });
}

const roleCodes = new Set([
  "owner", "manager", "accountant", "warehouse_keeper", "salesperson",
]);

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return response(405, { error: "method_not_allowed" });

  const url = Deno.env.get("SUPABASE_URL");
  const secretMapRaw = Deno.env.get("SUPABASE_SECRET_KEYS");
  const legacySecret = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  let secret = legacySecret;
  if (!secret && secretMapRaw) {
    try {
      const secretMap = JSON.parse(secretMapRaw);
      secret = secretMap.default ?? Object.values(secretMap)[0];
    } catch { /* handled below */ }
  }
  const publishable = Deno.env.get("SUPABASE_PUBLISHABLE_KEY")
    ?? Deno.env.get("SUPABASE_ANON_KEY");
  if (!url || !secret || !publishable) {
    return response(500, { error: "server_configuration_missing" });
  }

  const authorization = req.headers.get("Authorization") ?? "";
  const token = authorization.replace(/^Bearer\s+/i, "");
  if (!token) return response(401, { error: "authentication_required" });

  const userClient = createClient(url, publishable, {
    auth: { persistSession: false, autoRefreshToken: false },
    global: { headers: { Authorization: `Bearer ${token}` } },
  });
  const admin = createClient(url, secret, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: authData, error: authError } = await userClient.auth.getUser(token);
  const actor = authData.user;
  if (authError || !actor) return response(401, { error: "invalid_session" });

  const { data: actorProfile, error: actorError } = await admin
    .from("profiles")
    .select("id, role_code, is_active")
    .eq("id", actor.id)
    .maybeSingle();
  if (actorError || !actorProfile?.is_active
      || !["owner", "manager"].includes(actorProfile.role_code)) {
    return response(403, { error: "employee_management_forbidden" });
  }
  const isOwner = actorProfile.role_code === "owner";

  let body: Record<string, unknown>;
  try { body = await req.json(); }
  catch { return response(400, { error: "invalid_json" }); }

  const action = body.action;
  const email = typeof body.email === "string" ? body.email.trim().toLowerCase() : "";
  const role = typeof body.role_code === "string" ? body.role_code : "";
  const fullName = typeof body.full_name === "string" ? body.full_name.trim() : "";
  const phone = typeof body.phone === "string" ? body.phone.trim() : "";
  const jobTitle = typeof body.job_title === "string" ? body.job_title.trim() : "";
  const employeeNumber = typeof body.employee_number === "string" && body.employee_number.trim()
    ? body.employee_number.trim() : null;

  if (action === "set_role_permissions") {
    if (!isOwner) return response(403, { error: "owner_only" });
    const permissionRole = typeof body.role_code === "string" ? body.role_code : "";
    const permissionCodes = body.permission_codes;
    if (!["manager", "accountant", "warehouse_keeper", "salesperson"].includes(permissionRole)
        || !Array.isArray(permissionCodes)
        || !permissionCodes.every((value) => typeof value === "string")) {
      return response(400, { error: "invalid_role_permissions" });
    }
    const { error } = await admin.rpc("replace_role_permissions", {
      p_role_code: permissionRole,
      p_permission_codes: permissionCodes,
    });
    if (error) return response(400, { error: error.message });
    await admin.from("audit_logs").insert({
      actor_id: actor.id,
      action: "role.permissions.update",
      table_name: "role_permissions",
      record_id: permissionRole,
      new_data: { permission_codes: permissionCodes },
    });
    return response(200, { ok: true });
  }

  if (!["invite", "update", "set_active"].includes(String(action))) {
    return response(400, { error: "unsupported_action" });
  }
  if (action === "invite") {
    if (!email || !email.includes("@") || !fullName || !roleCodes.has(role)
        || role === "pending") {
      return response(400, { error: "invalid_employee_fields" });
    }
    if (role === "owner") {
      return response(403, { error: "owner_role_assignment_reserved" });
    }
    if (!isOwner && ["owner", "manager"].includes(role)) {
      return response(403, { error: "manager_cannot_assign_privileged_role" });
    }

    const { data: invited, error: inviteError } =
      await admin.auth.admin.inviteUserByEmail(email, {
        data: { full_name: fullName },
      });
    if (inviteError || !invited.user) {
      return response(400, { error: inviteError?.message ?? "invite_failed" });
    }

    const targetId = invited.user.id;
    const { error: profileError } = await admin.from("profiles").update({
      full_name: fullName,
      phone: phone || null,
      role_code: role,
      is_active: true,
      updated_at: new Date().toISOString(),
    }).eq("id", targetId);
    if (profileError) {
      return response(500, { error: "invited_but_profile_update_failed", user_id: targetId });
    }

    const { error: employeeError } = await admin.from("employees").insert({
      profile_id: targetId,
      employee_number: employeeNumber,
      job_title: jobTitle || null,
      hire_date: typeof body.hire_date === "string" ? body.hire_date : null,
      is_active: true,
    });
    if (employeeError) {
      await admin.from("profiles").update({ role_code: "pending", is_active: false })
        .eq("id", targetId);
      return response(500, { error: "invite_created_but_employee_record_failed", user_id: targetId });
    }

    await admin.from("audit_logs").insert({
      actor_id: actor.id,
      action: "employee.invite",
      table_name: "profiles",
      record_id: targetId,
      new_data: { email, role_code: role, full_name: fullName },
    });
    return response(200, { ok: true, user_id: targetId, invitation_sent: true });
  }

  const targetId = typeof body.profile_id === "string" ? body.profile_id : "";
  if (!targetId) return response(400, { error: "profile_id_required" });

  const { data: target, error: targetError } = await admin
    .from("profiles").select("id, role_code, is_active").eq("id", targetId).maybeSingle();
  if (targetError || !target) return response(404, { error: "employee_not_found" });

  if (!isOwner && ["owner", "manager"].includes(target.role_code)) {
    return response(403, { error: "manager_cannot_manage_privileged_account" });
  }
  if (target.role_code === "owner" && !isOwner) {
    return response(403, { error: "owner_account_protected" });
  }

  if (action === "update") {
    if (target.role_code === "owner" && role !== "owner") {
      return response(409, { error: "owner_role_protected" });
    }
    if (!roleCodes.has(role) || role === "pending") {
      return response(400, { error: "invalid_role" });
    }
    if (role === "owner" && target.role_code !== "owner") {
      return response(403, { error: "owner_role_assignment_reserved" });
    }
    if (!isOwner && ["owner", "manager"].includes(role)) {
      return response(403, { error: "manager_cannot_assign_privileged_role" });
    }
    const changes: Record<string, unknown> = { updated_at: new Date().toISOString() };
    if (typeof body.full_name === "string") changes.full_name = fullName;
    if (typeof body.phone === "string") changes.phone = phone || null;
    if (typeof body.role_code === "string") changes.role_code = role;
    const { error } = await admin.from("profiles").update(changes).eq("id", targetId);
    if (error) return response(500, { error: "profile_update_failed" });

    const employeeChanges: Record<string, unknown> = { updated_at: new Date().toISOString() };
    if (typeof body.job_title === "string") employeeChanges.job_title = jobTitle || null;
    if (typeof body.employee_number === "string") employeeChanges.employee_number = employeeNumber;
    const { error: employeeError } = await admin.from("employees")
      .update(employeeChanges).eq("profile_id", targetId);
    if (employeeError) return response(500, { error: "employee_update_failed" });

    await admin.from("audit_logs").insert({
      actor_id: actor.id, action: "employee.update", table_name: "profiles",
      record_id: targetId,
      new_data: { role_code: body.role_code, full_name: body.full_name, job_title: body.job_title },
    });
    return response(200, { ok: true });
  }

  if (action === "set_active") {
    const active = body.is_active;
    if (typeof active !== "boolean") return response(400, { error: "is_active_boolean_required" });
    if (targetId === actor.id && !active) {
      return response(400, { error: "cannot_deactivate_current_account" });
    }
    if (target.role_code === "owner" && !active) {
      const { count } = await admin.from("profiles")
        .select("id", { count: "exact", head: true })
        .eq("role_code", "owner").eq("is_active", true);
      if ((count ?? 0) <= 1) return response(409, { error: "cannot_disable_last_active_owner" });
    }
    const { error: profileError } = await admin.from("profiles")
      .update({ is_active: active, updated_at: new Date().toISOString() }).eq("id", targetId);
    if (profileError) return response(500, { error: "profile_status_update_failed" });
    const { error: employeeError } = await admin.from("employees")
      .update({ is_active: active, updated_at: new Date().toISOString() })
      .eq("profile_id", targetId);
    if (employeeError) return response(500, { error: "employee_status_update_failed" });

    await admin.from("audit_logs").insert({
      actor_id: actor.id, action: active ? "employee.activate" : "employee.deactivate",
      table_name: "profiles", record_id: targetId,
      old_data: { is_active: target.is_active }, new_data: { is_active: active },
    });
    return response(200, { ok: true, is_active: active });
  }

  return response(400, { error: "invalid_request" });
});
