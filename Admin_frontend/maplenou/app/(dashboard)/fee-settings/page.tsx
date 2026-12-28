"use client";

import { useEffect, useState } from "react";
import { apiClient, ApiException } from "@/lib/apiClient";
import { useAuth } from "@/lib/auth";
import { hasPermission } from "@/lib/permissions";
import type { FeeSettingsResponse, Page } from "@/lib/types";
import { Button, Card, ErrorState, LoadingState, PageHeader, Table, formatDate, formatFcfa } from "@/components/ui";

const inputClass = "w-full rounded-lg border border-border bg-surface px-3 py-2 text-sm text-foreground";

/**
 * Commission unique et frais de service (mise à jour des frais V2). Chaque modification crée une nouvelle version : elle
 * ne s'applique qu'aux NOUVELLES commandes, les commandes existantes gardent ce qui leur a été appliqué.
 */
export default function FeeSettingsPage() {
  const { user } = useAuth();
  const canEdit = hasPermission(user, "FEE_SETTINGS_WRITE");
  const [current, setCurrent] = useState<FeeSettingsResponse | null>(null);
  const [history, setHistory] = useState<FeeSettingsResponse[]>([]);
  const [ratePct, setRatePct] = useState("");
  const [serviceFee, setServiceFee] = useState("");
  const [reason, setReason] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  function load() {
    Promise.all([
      apiClient.get<FeeSettingsResponse>("/api/admin/fee-settings"),
      apiClient.get<Page<FeeSettingsResponse>>("/api/admin/fee-settings/history", { page: 0, size: 20 }),
    ])
      .then(([c, h]) => {
        setCurrent(c);
        setRatePct(String(+(c.commissionRate * 100).toFixed(2)));
        setServiceFee(String(c.serviceFee));
        setReason("");
        setHistory(h.content);
      })
      .catch((e) => setError(e instanceof ApiException ? e.message : "Erreur de chargement."));
  }

  useEffect(load, []);

  async function save() {
    if (!reason.trim()) {
      alert("Un motif de modification est obligatoire.");
      return;
    }
    const rate = Number(ratePct) / 100;
    const fee = Number(serviceFee);
    if (!(rate >= 0 && rate <= 0.5) || !(fee >= 0 && fee <= 10000)) {
      alert("Taux entre 0 et 50 %, frais de service entre 0 et 10 000 FCFA.");
      return;
    }
    if (!confirm("Ces nouveaux montants ne s'appliqueront qu'aux NOUVELLES commandes. Confirmer ?")) return;
    setSaving(true);
    try {
      await apiClient.put("/api/admin/fee-settings", { commissionRate: rate, serviceFee: fee, reason: reason.trim() });
      load();
    } catch (e) {
      alert(e instanceof ApiException ? e.message : "Erreur lors de l'enregistrement.");
    } finally {
      setSaving(false);
    }
  }

  if (error) return <ErrorState message={error} />;
  if (!current) return <LoadingState />;

  return (
    <div>
      <PageHeader
        title="Commission et frais de service"
        subtitle={`Version en vigueur : v${current.version}. Commission unique incluse dans le prix affiché ; frais de service payés une fois par commande, entièrement pour Maplenou.`}
      />
      <Card>
        <div className="grid gap-4 p-4 md:grid-cols-2">
          <label className="block text-sm">
            <span className="mb-1 block font-semibold text-foreground">Commission (%)</span>
            <input className={inputClass} value={ratePct} disabled={!canEdit} onChange={(e) => setRatePct(e.target.value)} />
            <span className="mt-1 block text-xs text-muted">Sur le prix de base, pour tous les produits (5 % au lancement).</span>
          </label>
          <label className="block text-sm">
            <span className="mb-1 block font-semibold text-foreground">Frais de service par commande (FCFA)</span>
            <input className={inputClass} value={serviceFee} disabled={!canEdit} onChange={(e) => setServiceFee(e.target.value)} />
            <span className="mt-1 block text-xs text-muted">Une seule fois par paiement (150 FCFA au lancement).</span>
          </label>
          <label className="block text-sm md:col-span-2">
            <span className="mb-1 block font-semibold text-foreground">Motif de la modification (obligatoire)</span>
            <input className={inputClass} value={reason} disabled={!canEdit} onChange={(e) => setReason(e.target.value)} />
          </label>
        </div>
        {canEdit ? (
          <div className="px-4 pb-4">
            <Button onClick={save} disabled={saving}>
              Enregistrer une nouvelle version
            </Button>
          </div>
        ) : (
          <p className="px-4 pb-4 text-xs text-muted">Lecture seule : seul le Super Admin modifie ces paramètres.</p>
        )}
      </Card>

      <h2 className="mb-3 mt-8 text-base font-bold text-foreground">Historique des versions</h2>
      <Card>
        <Table headers={["Version", "Date", "Commission", "Frais de service", "Motif"]}>
          {history.map((h) => (
            <tr key={h.version}>
              <td className="px-4 py-3 font-semibold">v{h.version}</td>
              <td className="px-4 py-3 text-muted">{formatDate(h.createdAt)}</td>
              <td className="px-4 py-3">{+(h.commissionRate * 100).toFixed(2)} %</td>
              <td className="px-4 py-3">{formatFcfa(h.serviceFee)}</td>
              <td className="px-4 py-3 text-muted">{h.changeReason}</td>
            </tr>
          ))}
        </Table>
      </Card>
    </div>
  );
}
