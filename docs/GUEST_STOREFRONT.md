# Guest Storefront and Owner Activation

## Intended first-entry behavior

1. A device connects once to the shop's local HTTPS server.
2. The app checks server health and setup status.
3. The app opens the native Android guest storefront immediately. A visitor does not need an account or password to browse.
4. The storefront reads only published/active catalog information from public read-only endpoints.
5. The footer exposes staff login. The one-time owner activation action is shown only while the server reports that no active SUPER_ADMIN has been provisioned.
6. The first owner provisions the protected SUPER_ADMIN account using the one-time bootstrap token generated/configured on the server. The bootstrap endpoint becomes unavailable after successful provisioning.
7. The owner completes store identity setup, then reaches the management workspace and can add products and staff accounts.
8. Employees sign in with accounts and passwords created by the owner; the server validates roles and permissions.

## Public read-only endpoints

- `GET /api/v1/storefront`: store display name and public theme colors only.
- `GET /api/v1/storefront/products?q=&categoryId=`: active products only. The response intentionally omits cost price, internal stock quantities, supplier data, and administrative fields.
- `GET /api/v1/storefront/categories`: active categories only.

These endpoints are read-only. No public order creation, payment, customer registration, stock mutation, or employee management is exposed by this change.

## Security boundary

- Owner provisioning still requires the server-side bootstrap token; no default owner password is created.
- Owner activation is not a public account-registration endpoint.
- Staff account creation remains authenticated and permission-checked.
- The public catalog is suitable only for devices able to reach the local server; it does not publish the store to the public internet.
- A guest can see only active product name, SKU, description, retail price/discount, unit and featured status.
- Product images and cart/checkout/customer workflows are not part of this first storefront increment and must be implemented before claiming a complete customer shopping journey.

## Visual direction

The storefront uses native Jetpack Compose and elevated rounded cards with a white/soft-surface visual hierarchy. Brand HEX values must come from the owner's confirmed palette or centrally saved store identity; do not invent a substitute palette. The exact earlier palette image/HEX values were not present in the accessible project context at the time of this increment, so final brand-color matching remains pending the source palette.
