"use client";


interface FormFieldProps {
    label: string;
    value: string;
    onChange: (v: string) => void;
    placeholder?: string;
    required?: boolean;
}

export function FormField({ label, value, onChange, placeholder, required }: FormFieldProps) {
    return (
        <label className="block">
            <span className="mb-1 block text-xs font-semibold text-slate-400">
                {label}{" "}
                {required && <span className="text-[#F48A5B]">*</span>}
            </span>
            <input
                value={value}
                onChange={(e) => onChange(e.target.value)}
                placeholder={placeholder}
                className="w-full rounded-lg border border-white/8 bg-[#1D1F2A] px-3 py-2 text-xs text-white placeholder:text-slate-600 outline-none focus:border-[#73747a]/50 transition"
            />
        </label>
    );
}


interface FormSelectProps {
    label: string;
    value: string;
    options: { value: string; label: string }[];
    onChange: (v: string) => void;
}

export function FormSelect({ label, value, options, onChange }: FormSelectProps) {
    return (
        <label className="block">
            <span className="mb-1 block text-xs font-semibold text-slate-400">{label}</span>
            <select
                value={value}
                onChange={(e) => onChange(e.target.value)}
                className="w-full rounded-lg border border-white/8 bg-[#1D1F2A] px-3 py-2 text-xs text-white outline-none focus:border-[#73747a]/50 transition cursor-pointer"
            >
                {options.map((o) => (
                    <option key={o.value} value={o.value}>
                        {o.label}
                    </option>
                ))}
            </select>
        </label>
    );
}
