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
            <span className="mb-1.5 block text-xs font-semibold text-slate-300">
                {label}{" "}
                {required && <span className="text-[#F48A5B]">*</span>}
            </span>
            <input
                value={value}
                onChange={(e) => onChange(e.target.value)}
                placeholder={placeholder}
                className="w-full h-9 rounded-xl border border-slate-800 bg-[#090a0d] px-3 text-xs text-white placeholder:text-slate-500 outline-none focus:border-orange-500/60 transition"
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
            <span className="mb-1.5 block text-xs font-semibold text-slate-300">{label}</span>
            <select
                value={value}
                onChange={(e) => onChange(e.target.value)}
                className="w-full h-9 rounded-xl border border-slate-800 bg-[#090a0d] px-3 text-xs text-white outline-none focus:border-orange-500/60 transition cursor-pointer"
            >
                {options.map((o) => (
                    <option key={o.value} value={o.value} className="bg-[#14151b] text-white">
                        {o.label}
                    </option>
                ))}
            </select>
        </label>
    );
}
