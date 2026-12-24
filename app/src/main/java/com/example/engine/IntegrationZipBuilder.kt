package com.example.engine

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.MerchantProfile
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class IntegrationFile(
    val path: String,
    val title: String,
    val language: String,
    val content: String,
)

/**
 * Generates ready-to-use website integration files (SDK, Next.js, Express, PHP, React,
 * Prisma schema, OpenAPI spec, .env.example, README) and bundles them into a real ZIP archive.
 * Never embeds real secret keys directly into public frontend code.
 */
object IntegrationZipBuilder {

    fun generateFiles(
        profile: MerchantProfile,
        publicKey: String?,
        baseUrl: String = "https://api.payverify.example.com",
    ): List<IntegrationFile> {
        val mId = profile.merchantId.ifBlank { "PV-MER-XXXXXX" }
        val pubKey = publicKey?.ifBlank { "paste_public_key_here" } ?: "paste_public_key_here"
        val upiId = profile.upiId.ifBlank { "merchant@okaxis" }
        val display = profile.upiDisplayName.ifBlank { profile.businessName.ifBlank { "Merchant" } }

        return listOf(
            IntegrationFile(
                path = ".env.example",
                title = ".env.example",
                language = "env",
                content = """
                    # PayVerify Server-Side Environment Configuration
                    # Copy this file to .env and fill in secrets from your PayVerify Dashboard.
                    # NEVER commit real secrets to Git or prefix them with NEXT_PUBLIC_ / VITE_.
                    PAYVERIFY_BASE_URL=$baseUrl
                    PAYVERIFY_MERCHANT_ID=$mId
                    PAYVERIFY_PUBLIC_KEY=$pubKey
                    PAYVERIFY_SECRET_KEY=paste_secret_key_here
                    PAYVERIFY_WEBHOOK_SECRET=paste_webhook_secret_here
                    PAYVERIFY_UPI_ID=$upiId
                    PAYVERIFY_DISPLAY_NAME="$display"
                """.trimIndent()
            ),
            IntegrationFile(
                path = "sdk/payverify.js",
                title = "payverify.js",
                language = "javascript",
                content = """
                    /**
                     * PayVerify Browser-Safe SDK
                     * Communicates ONLY with YOUR server-side proxy endpoints.
                     * Secret API keys never enter browser JavaScript.
                     */
                    export default class PayVerify {
                      constructor({ publicKey, apiBasePath = "/api/payverify" }) {
                        if (!publicKey) throw new Error("PayVerify publicKey is required");
                        this.publicKey = publicKey;
                        this.apiBasePath = apiBasePath.replace(/\/$/, "");
                      }

                      async createOrder({ amount, currency = "INR", note = "" }) {
                        const res = await fetch(`${'$'}{this.apiBasePath}/orders`, {
                          method: "POST",
                          headers: {
                            "Content-Type": "application/json",
                            "X-PayVerify-Public-Key": this.publicKey,
                          },
                          body: JSON.stringify({ amount: Number(amount), currency, note }),
                        });
                        if (!res.ok) throw new Error(`Order creation failed (${'$'}{res.status})`);
                        return res.json();
                      }

                      async getOrderStatus(orderRef) {
                        const res = await fetch(
                          `${'$'}{this.apiBasePath}/orders/${'$'}{encodeURIComponent(orderRef)}`,
                          { headers: { "X-PayVerify-Public-Key": this.publicKey } }
                        );
                        if (!res.ok) throw new Error(`Status check failed (${'$'}{res.status})`);
                        return res.json();
                      }
                    }
                """.trimIndent()
            ),
            IntegrationFile(
                path = "backend/express-routes.js",
                title = "Express Routes",
                language = "javascript",
                content = """
                    import express from "express";
                    import crypto from "node:crypto";

                    const router = express.Router();

                    const BASE_URL = process.env.PAYVERIFY_BASE_URL;
                    const MERCHANT_ID = process.env.PAYVERIFY_MERCHANT_ID;
                    const SECRET_KEY = process.env.PAYVERIFY_SECRET_KEY;
                    const WEBHOOK_SECRET = process.env.PAYVERIFY_WEBHOOK_SECRET;

                    function verifyWebhookSignature(rawBody, signatureHeader, toleranceSec = 300) {
                      if (!signatureHeader || !WEBHOOK_SECRET) return false;
                      const parts = Object.fromEntries(
                        signatureHeader.split(",").map((kv) => kv.split("="))
                      );
                      const ts = Number(parts.t);
                      const sig = parts.v1;
                      if (!ts || !sig) return false;
                      if (Math.abs(Math.floor(Date.now() / 1000) - ts) > toleranceSec) return false;
                      const expected = crypto
                        .createHmac("sha256", WEBHOOK_SECRET)
                        .update(`${'$'}{ts}.${'$'}{rawBody}`)
                        .digest("hex");
                      return crypto.timingSafeEqual(
                        Buffer.from(expected, "hex"),
                        Buffer.from(sig, "hex")
                      );
                    }

                    // POST /api/payverify/orders
                    router.post("/orders", async (req, res) => {
                      const { amount, currency = "INR", note = "" } = req.body;
                      if (!amount || Number(amount) <= 0) {
                        return res.status(400).json({ error: "Valid positive amount required" });
                      }
                      const orderRef = "PV" + crypto.randomBytes(4).toString("hex").toUpperCase();
                      const upiUri = `upi://pay?pa=${'$'}{encodeURIComponent(process.env.PAYVERIFY_UPI_ID)}&pn=${'$'}{encodeURIComponent(process.env.PAYVERIFY_DISPLAY_NAME)}&am=${'$'}{Number(amount).toFixed(2)}&cu=INR&tn=${'$'}{encodeURIComponent(orderRef)}&tr=${'$'}{encodeURIComponent(orderRef)}`;

                      // Persist order in your PostgreSQL DB with status: PENDING
                      return res.status(201).json({
                        merchantId: MERCHANT_ID,
                        orderRef,
                        amount: Number(amount),
                        currency,
                        note,
                        upiUri,
                        status: "PENDING",
                      });
                    });

                    // POST /api/payverify/webhook (use express.raw({ type: "application/json" }))
                    router.post("/webhook", express.raw({ type: "application/json" }), (req, res) => {
                      const rawBody = req.body.toString("utf8");
                      const sig = req.header("X-PayVerify-Signature");
                      if (!verifyWebhookSignature(rawBody, sig)) {
                        return res.status(401).json({ error: "Invalid webhook signature" });
                      }
                      const event = JSON.parse(rawBody);
                      // Idempotently update order status in DB using event.orderRef + event.utrReference
                      console.log("Verified PayVerify event:", event.eventType, event.orderRef);
                      return res.status(200).json({ received: true });
                    });

                    export default router;
                """.trimIndent()
            ),
            IntegrationFile(
                path = "backend/nextjs-route.ts",
                title = "Next.js API Route",
                language = "typescript",
                content = """
                    // app/api/payverify/webhook/route.ts
                    import { NextRequest, NextResponse } from "next/server";
                    import crypto from "node:crypto";

                    export async function POST(req: NextRequest) {
                      const rawBody = await req.text();
                      const sigHeader = req.headers.get("x-payverify-signature") ?? "";
                      const secret = process.env.PAYVERIFY_WEBHOOK_SECRET ?? "";

                      const parts = Object.fromEntries(sigHeader.split(",").map((p) => p.split("=")));
                      const ts = Number(parts.t);
                      const provided = parts.v1 ?? "";

                      if (!secret || !ts || !provided) {
                        return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
                      }
                      // Replay window: 5 minutes
                      if (Math.abs(Math.floor(Date.now() / 1000) - ts) > 300) {
                        return NextResponse.json({ error: "Expired signature" }, { status: 401 });
                      }

                      const expected = crypto
                        .createHmac("sha256", secret)
                        .update(`${'$'}{ts}.${'$'}{rawBody}`)
                        .digest("hex");

                      const valid =
                        expected.length === provided.length &&
                        crypto.timingSafeEqual(Buffer.from(expected, "hex"), Buffer.from(provided, "hex"));

                      if (!valid) {
                        return NextResponse.json({ error: "Signature mismatch" }, { status: 401 });
                      }

                      const payload = JSON.parse(rawBody);
                      // TODO: Update Prisma Order where orderRef = payload.orderRef to SUCCESS idempotently
                      return NextResponse.json({ ok: true, orderRef: payload.orderRef });
                    }
                """.trimIndent()
            ),
            IntegrationFile(
                path = "backend/php-integration.php",
                title = "PHP Integration",
                language = "php",
                content = """
                    <?php
                    // PayVerify Webhook Verification Handler (PHP 8+)
                    declare(strict_types=1);

                    ${'$'}secret = getenv('PAYVERIFY_WEBHOOK_SECRET') ?: '';
                    ${'$'}rawBody = file_get_contents('php://input');
                    ${'$'}sigHeader = ${'$'}_SERVER['HTTP_X_PAYVERIFY_SIGNATURE'] ?? '';

                    parse_str(str_replace(',', '&', ${'$'}sigHeader), ${'$'}parts);
                    ${'$'}ts = isset(${'$'}parts['t']) ? (int) ${'$'}parts['t'] : 0;
                    ${'$'}v1 = ${'$'}parts['v1'] ?? '';

                    if (!${'$'}secret || !${'$'}ts || !${'$'}v1 || abs(time() - ${'$'}ts) > 300) {
                        http_response_code(401);
                        echo json_encode(['error' => 'Invalid or expired signature']);
                        exit;
                    }

                    ${'$'}expected = hash_hmac('sha256', ${'$'}ts . '.' . ${'$'}rawBody, ${'$'}secret);
                    if (!hash_equals(${'$'}expected, ${'$'}v1)) {
                        http_response_code(401);
                        echo json_encode(['error' => 'Signature mismatch']);
                        exit;
                    }

                    ${'$'}event = json_decode(${'$'}rawBody, true);
                    http_response_code(200);
                    echo json_encode(['received' => true, 'orderRef' => ${'$'}event['orderRef'] ?? null]);
                """.trimIndent()
            ),
            IntegrationFile(
                path = "frontend/CheckoutExample.tsx",
                title = "React Checkout",
                language = "tsx",
                content = """
                    import React, { useState } from "react";
                    import PayVerify from "../sdk/payverify";

                    const pv = new PayVerify({
                      publicKey: process.env.NEXT_PUBLIC_PAYVERIFY_KEY || "$pubKey",
                    });

                    export function CheckoutButton({ amount = 499 }: { amount?: number }) {
                      const [order, setOrder] = useState<{ orderRef: string; upiUri: string } | null>(null);
                      const [status, setStatus] = useState<string>("IDLE");

                      async function handlePay() {
                        setStatus("CREATING");
                        const created = await pv.createOrder({ amount, currency: "INR", note: "Website Order" });
                        setOrder(created);
                        setStatus("PENDING");
                      }

                      return (
                        <div>
                          <button onClick={handlePay}>Pay ₹{amount} via UPI</button>
                          {order && (
                            <p>Order {order.orderRef} — Status: {status}</p>
                          )}
                        </div>
                      );
                    }
                """.trimIndent()
            ),
            IntegrationFile(
                path = "database/schema.prisma",
                title = "Prisma Schema",
                language = "prisma",
                content = """
                    // PostgreSQL schema for PayVerify production backend
                    datasource db {
                      provider = "postgresql"
                      url      = env("DATABASE_URL")
                    }

                    generator client {
                      provider = "prisma-client-js"
                    }

                    enum OrderStatus {
                      CREATED
                      PENDING
                      SUCCESS
                      FAILED
                      EXPIRED
                      UNDER_REVIEW
                    }

                    model User {
                      id        String    @id @default(cuid())
                      email     String    @unique
                      merchants Merchant[]
                      createdAt DateTime  @default(now())
                    }

                    model Merchant {
                      id                String          @id @default(cuid())
                      merchantId        String          @unique
                      userId            String
                      user              User            @relation(fields: [userId], references: [id])
                      businessName      String
                      displayName       String
                      websiteUrl        String?
                      webhookUrl        String?
                      accountStatus     String          @default("ACTIVE")
                      upiAccounts       UpiAccount[]
                      credentials       ApiCredential[]
                      devices           Device[]
                      orders            Order[]
                      transactions      Transaction[]
                      webhookEvents     WebhookEvent[]
                      auditLogs         AuditLog[]
                      createdAt         DateTime        @default(now())
                      updatedAt         DateTime        @updatedAt
                    }

                    model UpiAccount {
                      id              String   @id @default(cuid())
                      merchantId      String
                      merchant        Merchant @relation(fields: [merchantId], references: [id])
                      upiId           String
                      displayName     String
                      bankName        String?
                      accountLastFour String?
                      isPrimary       Boolean  @default(true)
                    }

                    model ApiCredential {
                      id                  String   @id @default(cuid())
                      merchantId          String
                      merchant            Merchant @relation(fields: [merchantId], references: [id])
                      label               String
                      publicKey           String   @unique
                      secretKeyHash       String
                      webhookSecretHash   String
                      deviceTokenHash     String
                      status              String   @default("ACTIVE")
                      createdAt           DateTime @default(now())
                    }

                    model Device {
                      id                        String   @id @default(cuid())
                      merchantId                String
                      merchant                  Merchant @relation(fields: [merchantId], references: [id])
                      deviceName                String
                      model                     String
                      smsPermissionGranted      Boolean  @default(false)
                      notificationAccessGranted Boolean  @default(false)
                      status                    String   @default("ACTIVE")
                      lastSyncAt                DateTime?
                    }

                    model Order {
                      id                 String      @id @default(cuid())
                      merchantId         String
                      merchant           Merchant    @relation(fields: [merchantId], references: [id])
                      orderRef           String      @unique
                      amountInr          Decimal     @db.Decimal(12, 2)
                      currency           String      @default("INR")
                      upiUri             String
                      status             OrderStatus @default(PENDING)
                      verificationSource String      @default("QR_ONLY")
                      utrReference       String?
                      createdAt          DateTime    @default(now())
                      updatedAt          DateTime    @updatedAt
                    }

                    model Transaction {
                      id                 String   @id @default(cuid())
                      merchantId         String
                      merchant           Merchant @relation(fields: [merchantId], references: [id])
                      orderRef           String?
                      amountInr          Decimal  @db.Decimal(12, 2)
                      txType             String
                      status             String
                      verificationSource String
                      utrReference       String?
                      messageFingerprint String   @unique
                      createdAt          DateTime @default(now())
                    }

                    model WebhookEvent {
                      id             String   @id @default(cuid())
                      merchantId     String
                      merchant       Merchant @relation(fields: [merchantId], references: [id])
                      eventType      String
                      targetUrl      String
                      orderRef       String?
                      deliveryStatus String
                      httpStatusCode Int
                      createdAt      DateTime @default(now())
                    }

                    model AuditLog {
                      id           String   @id @default(cuid())
                      merchantId   String
                      merchant     Merchant @relation(fields: [merchantId], references: [id])
                      action       String
                      resourceType String
                      resourceId   String?
                      details      String
                      createdAt    DateTime @default(now())
                    }
                """.trimIndent()
            ),
            IntegrationFile(
                path = "README.md",
                title = "README.md",
                language = "markdown",
                content = """
                    # PayVerify Website Integration Pack

                    Merchant ID: **$mId**
                    Configured UPI ID: **$upiId**

                    ## Quick Setup
                    1. Copy `.env.example` to `.env` on your **backend server** (never commit secrets).
                    2. Paste your Secret API Key and Webhook Secret shown once during key generation.
                    3. Mount `backend/express-routes.js` (or `backend/nextjs-route.ts` / `backend/php-integration.php`).
                    4. Import `sdk/payverify.js` in your frontend using ONLY your Public API Key.
                    5. Configure your HTTPS webhook URL inside the PayVerify Android app → Integrate tab.

                    ## Security Best Practices
                    - Always verify `X-PayVerify-Signature` using HMAC-SHA256 and a 5-minute replay window.
                    - Treat Android SMS / notification alerts strictly as **supplementary signals**.
                    - Use an authorized bank or payment gateway webhook as the authoritative source for settling orders.
                    - Enforce idempotency using `orderRef` and `utrReference`.
                """.trimIndent()
            ),
        )
    }

    fun buildZipBytes(files: List<IntegrationFile>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            files.forEach { file ->
                zos.putNextEntry(ZipEntry(file.path))
                zos.write(file.content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    fun shareZip(context: Context, merchantId: String, files: List<IntegrationFile>) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeId = merchantId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "merchant" }
        val zipFile = File(dir, "payverify-integration-$safeId.zip")
        FileOutputStream(zipFile).use { it.write(buildZipBytes(files)) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "PayVerify Integration Pack ($merchantId)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Integration ZIP"))
    }
}
