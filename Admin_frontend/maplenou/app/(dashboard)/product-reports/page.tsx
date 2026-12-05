"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiException } from "@/lib/apiClient";
import { useAuth } from "@/lib/auth";
import { hasPermission } from "@/lib/permissions";
import type { Page, ProductReportResponse } from "@/lib/types";
import {
  Button,
  Card,
  EmptyState,
  ErrorState,
  LoadingState,
  PageHeader,
  Pagination,
  StatusBadge,
  Table,
  formatDate,
} from "@/components/ui";

const REASONS: Record<string, string> = {
  PROHIBITED_PRODUCT: "Produit interdit",
  COUNTERFEIT: "Contrefaçon",
  MISLEADING: "Annonce trompeuse",
  OTHER: "Autre",
};

const STATUSES: Record<string, string> = {
  OPEN: "À traiter",
  DISMISSED: "Non fondé",
  PRODUCT_REMOVED: "Annonce retirée",
};

export default function ProductReportsPage() {
  const { user } = useAuth();
  const canWrite = hasPermission(user, "MODERATION_WRITE");
  const [status, setStatus] = useState<"OPEN" | "">("OPEN");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<Page<ProductReportResponse> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [actingId, setActingId] = useState<string | null>(null);

  function load() {
    setLoading(true);
    setError(null);
    apiClient
      .get<Page<ProductReportResponse>>("/api/admin/product-reports", { page, size: 20, ...(status ? { status } : {}) })
      .then(setData)
      .catch((e) => setError(e instanceof ApiException ? e.message : "Erreur de chargement."))
      .finally(() => setLoading(false));
  }

  useEffect(load, [page, status]);

  async function handle(r: ProductReportResponse, action: "DISMISS" | "REMOVE") {
    const note = prompt(action === "REMOVE" ? "Motif du retrait de l'annonce :" : "Pourquoi le signalement n'est pas fondé ?") ?? "";
    if (action === "REMOVE" && !note.trim()) return;
    setActingId(r.id);
    try {
      await apiClient.patch(`/api/admin/product-reports/${r.id}`, { action, note });
      load();
    } catch (e) {
      alert(e instanceof ApiException ? e.message : "Erreur.");
    } finally {
      setActingId(null);
    }
  }

  return (
    <div>
      <PageHeader
        title="Annonces signalées"
        subtitle="Signalements faits par les utilisateurs (produits interdits, contrefaçons...). Retirer une annonce l'archive et empêche le vendeur de la remettre en ligne."
      />
      <div className="mb-4 flex gap-2">
        {([["OPEN", "À traiter"], ["", "Tous"]] as const).map(([value, label]) => (
          <Button key={value} variant={status === value ? "primary" : "secondary"} onClick={() => { setPage(0); setStatus(value); }}>
            {label}
          </Button>
        ))}
      </div>

      {loading && <LoadingState />}
      {error && <ErrorState message={error} />}

      {data && (
        <Card>
          {data.content.length === 0 ? (
            <EmptyState message="Aucune annonce signalée." />
          ) : (
            <Table headers={["Annonce", "Boutique", "Motif", "Détails", "Date", "Statut", canWrite ? "Actions" : ""]}>
              {data.content.map((r) => (
                <tr key={r.id}>
                  <td className="px-4 py-3 font-medium text-foreground">{r.productName}</td>
                  <td className="px-4 py-3 text-muted">{r.shopName}</td>
                  <td className="px-4 py-3 text-muted">{REASONS[r.reason] ?? r.reason}</td>
                  <td className="px-4 py-3 text-muted">{r.details}</td>
                  <td className="px-4 py-3 text-muted">{formatDate(r.createdAt)}</td>
                  <td className="px-4 py-3">
                    <StatusBadge status={r.status} label={STATUSES[r.status] ?? r.status} />
                  </td>
                  <td className="px-4 py-3">
                    {canWrite && r.status === "OPEN" && (
                      <div className="flex gap-2">
                        <Button variant="danger" onClick={() => handle(r, "REMOVE")} disabled={actingId === r.id}>
                          Retirer l&apos;annonce
                        </Button>
                        <Button variant="secondary" onClick={() => handle(r, "DISMISS")} disabled={actingId === r.id}>
                          Non fondé
                        </Button>
                      </div>
                    )}
                  </td>
                </tr>
              ))}
            </Table>
          )}
        </Card>
      )}
      {data && <Pagination page={data.number} totalPages={data.totalPages} onChange={setPage} />}
    </div>
  );
}
