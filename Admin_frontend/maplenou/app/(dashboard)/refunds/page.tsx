"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiException } from "@/lib/apiClient";
import { useAuth } from "@/lib/auth";
import { hasPermission } from "@/lib/permissions";
import type { Page, RefundResponse } from "@/lib/types";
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
  formatFcfa,
} from "@/components/ui";

const REASONS: Record<string, string> = {
  SELLER_REJECTED: "Refus du vendeur",
  BUYER_CANCELLED: "Annulée par l'acheteur",
  CANCELLATION_APPROVED: "Annulation acceptée",
  ADMIN_CANCELLED: "Annulée par Maplenou",
};

export default function RefundsPage() {
  const { user } = useAuth();
  const canPay = hasPermission(user, "REFUNDS_WRITE");
  const [status, setStatus] = useState<"PENDING" | "PAID" | "">("PENDING");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<Page<RefundResponse> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [actingId, setActingId] = useState<string | null>(null);

  function load() {
    setLoading(true);
    setError(null);
    apiClient
      .get<Page<RefundResponse>>("/api/admin/refunds", { page, size: 20, ...(status ? { status } : {}) })
      .then(setData)
      .catch((e) => setError(e instanceof ApiException ? e.message : "Erreur de chargement."))
      .finally(() => setLoading(false));
  }

  useEffect(load, [page, status]);

  async function markPaid(r: RefundResponse) {
    const note = prompt(`Remboursement de ${formatFcfa(r.amount)} à ${r.buyerName} (${r.buyerPhone}).\nRéférence du paiement effectué (optionnel) :`);
    if (note === null) return;
    setActingId(r.id);
    try {
      await apiClient.patch(`/api/admin/refunds/${r.id}/paid`, { note });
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
        title="Remboursements acheteurs"
        subtitle="Commandes annulées ou refusées après paiement. Effectuez le remboursement (même moyen de paiement ou numéro mobile money utilisé) sous 7 jours, puis marquez-le « payé »."
      />
      <div className="mb-4 flex gap-2">
        {([["PENDING", "À rembourser"], ["PAID", "Remboursés"], ["", "Tous"]] as const).map(([value, label]) => (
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
            <EmptyState message="Aucun remboursement." />
          ) : (
            <Table headers={["Commande", "Acheteur", "Montant", "Motif", "À faire avant", "Statut", canPay ? "Action" : ""]}>
              {data.content.map((r) => (
                <tr key={r.id}>
                  <td className="px-4 py-3 font-medium text-foreground">{r.orderNumber}</td>
                  <td className="px-4 py-3 text-muted">
                    {r.buyerName}
                    <div className="text-xs">{r.buyerPhone}</div>
                  </td>
                  <td className="px-4 py-3 font-semibold text-foreground">{formatFcfa(r.amount)}</td>
                  <td className="px-4 py-3 text-muted">
                    {REASONS[r.reason] ?? r.reason}
                    {r.reasonText && <div className="text-xs">{r.reasonText}</div>}
                  </td>
                  <td className={`px-4 py-3 ${r.overdue ? "font-semibold text-error" : "text-muted"}`}>
                    {formatDate(r.dueAt)}
                    {r.overdue && <div className="text-xs">En retard</div>}
                  </td>
                  <td className="px-4 py-3">
                    <StatusBadge status={r.status} label={r.status === "PAID" ? "Remboursé" : "À rembourser"} />
                  </td>
                  <td className="px-4 py-3">
                    {canPay && r.status === "PENDING" && (
                      <Button onClick={() => markPaid(r)} disabled={actingId === r.id}>
                        Marquer remboursé
                      </Button>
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
