"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiException } from "@/lib/apiClient";
import { useAuth } from "@/lib/auth";
import { hasPermission } from "@/lib/permissions";
import type { CancellationRequestResponse, Page } from "@/lib/types";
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

const SUB_ORDER_LABELS: Record<string, string> = {
  PREPARING: "En préparation",
  READY_FOR_PICKUP: "Prête pour ramassage",
  IN_DELIVERY: "En livraison",
  CANCELLED: "Annulée",
};

export default function CancellationRequestsPage() {
  const { user } = useAuth();
  const canDecide = hasPermission(user, "ORDERS_WRITE");
  const [status, setStatus] = useState<"PENDING" | "">("PENDING");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<Page<CancellationRequestResponse> | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [actingId, setActingId] = useState<string | null>(null);

  function load() {
    setLoading(true);
    setError(null);
    apiClient
      .get<Page<CancellationRequestResponse>>("/api/admin/cancellation-requests", { page, size: 20, ...(status ? { status } : {}) })
      .then(setData)
      .catch((e) => setError(e instanceof ApiException ? e.message : "Erreur de chargement."))
      .finally(() => setLoading(false));
  }

  useEffect(load, [page, status]);

  async function decide(r: CancellationRequestResponse, approved: boolean) {
    const note = prompt(approved ? "Note pour l'acheteur (optionnel) :" : "Motif du refus (transmis à l'acheteur) :") ?? "";
    if (!approved && !note.trim()) return;
    setActingId(r.id);
    try {
      await apiClient.post(`/api/admin/cancellation-requests/${r.id}/decision`, { approved, note });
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
        title="Demandes d'annulation"
        subtitle="Demandes faites par les acheteurs après l'acceptation du vendeur. Examinez l'état de préparation : accepter annule la commande et crée le remboursement."
      />
      <div className="mb-4 flex gap-2">
        {([["PENDING", "En attente"], ["", "Toutes"]] as const).map(([value, label]) => (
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
            <EmptyState message="Aucune demande d'annulation." />
          ) : (
            <Table headers={["Commande", "Acheteur", "Boutique", "État actuel", "Motif", "Demandée le", "Statut", canDecide ? "Actions" : ""]}>
              {data.content.map((r) => (
                <tr key={r.id}>
                  <td className="px-4 py-3 font-medium text-foreground">{r.orderNumber}</td>
                  <td className="px-4 py-3 text-muted">{r.buyerName}</td>
                  <td className="px-4 py-3 text-muted">{r.shopName}</td>
                  <td className="px-4 py-3 text-muted">{r.subOrderStatus ? SUB_ORDER_LABELS[r.subOrderStatus] ?? r.subOrderStatus : "—"}</td>
                  <td className="px-4 py-3 text-muted">{r.reason}</td>
                  <td className="px-4 py-3 text-muted">{formatDate(r.createdAt)}</td>
                  <td className="px-4 py-3">
                    <StatusBadge status={r.status} label={r.status === "PENDING" ? "En attente" : r.status === "APPROVED" ? "Acceptée" : "Refusée"} />
                  </td>
                  <td className="px-4 py-3">
                    {canDecide && r.status === "PENDING" && (
                      <div className="flex gap-2">
                        <Button onClick={() => decide(r, true)} disabled={actingId === r.id}>
                          Accepter
                        </Button>
                        <Button variant="danger" onClick={() => decide(r, false)} disabled={actingId === r.id}>
                          Refuser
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
